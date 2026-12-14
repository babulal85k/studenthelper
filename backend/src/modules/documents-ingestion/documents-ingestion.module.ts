import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Injectable,
  Logger,
  Module,
  NotFoundException,
  Param,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiTags } from '@nestjs/swagger';
import { ExtractionStatus, Prisma } from '@prisma/client';
import { IsOptional, IsString, IsUrl, Length } from 'class-validator';
import * as fs from 'fs';
import * as path from 'path';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { assertSafeExternalHttpsUrl } from '../collectors/base/http-fetch.client';
import { DocumentSecurityValidator, MAX_DOCUMENT_BYTES } from './document-security.validator';
import { PdfExtractorService } from './pdf-extractor.service';

export class ManualDocumentUploadDto {
  @ApiProperty() @IsString() sourceId!: string;
  @ApiProperty() @IsString() @Length(3, 180) fileName!: string;
  @ApiProperty() @IsUrl({ protocols: ['https'], require_protocol: true }) originalUrl!: string;
  @ApiProperty({ description: 'Base64-encoded official PDF, JPEG, or PNG bytes' })
  @IsString()
  contentBase64!: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() declaredMimeType?: string;
}

@Injectable()
export class DocumentsIngestionService {
  private readonly logger = new Logger(DocumentsIngestionService.name);
  private readonly storageDir: string;

  constructor(
    private readonly prisma: PrismaService,
    private readonly validator: DocumentSecurityValidator,
    private readonly pdfExtractor: PdfExtractorService,
    private readonly auditService: AuditService,
  ) {
    this.storageDir =
      process.env.DOCUMENT_STORAGE_DIR ??
      path.resolve(process.cwd(), 'storage', 'official-documents');
  }

  listDocuments(status?: ExtractionStatus) {
    return this.prisma.sourceDocument.findMany({
      where: status ? { extractionStatus: status } : undefined,
      include: {
        source: {
          select: {
            id: true,
            sourceName: true,
            authority: { select: { code: true, name: true } },
          },
        },
      },
      orderBy: { downloadedAt: 'desc' },
      take: 100,
    });
  }

  async getDocumentById(id: string) {
    const doc = await this.prisma.sourceDocument.findUnique({
      where: { id },
      include: {
        source: { include: { authority: true } },
        extractedRecords: true,
      },
    });
    if (!doc) {
      throw new NotFoundException(`Source document '${id}' not found.`);
    }
    return doc;
  }

  /**
   * Downloads (if not cached), validates, stores immutably, and extracts text/tables from a queued SourceDocument.
   */
  async processQueuedDocument(documentId: string, adminId?: string) {
    const doc = await this.prisma.sourceDocument.findUnique({ where: { id: documentId } });
    if (!doc) {
      throw new NotFoundException(`Source document '${documentId}' not found.`);
    }

    await this.prisma.sourceDocument.update({
      where: { id: doc.id },
      data: { extractionStatus: ExtractionStatus.PROCESSING, errorMessage: null },
    });

    try {
      const { buffer, declaredMime } = await this.loadOrDownloadBytes(doc.originalUrl, doc.storageUri);
      const scan = this.validator.assertSafeOrThrow(buffer, declaredMime ?? doc.mimeType);
      const immutablePath = this.saveImmutableOriginal(buffer, scan.sha256Hash, scan.detectedMimeType);

      if (scan.detectedMimeType !== 'application/pdf') {
        // Official image notice (JPEG/PNG) — requires OCR in Milestone 6
        const updated = await this.prisma.sourceDocument.update({
          where: { id: doc.id },
          data: {
            storageUri: immutablePath,
            mimeType: scan.detectedMimeType,
            fileSizeBytes: scan.fileSizeBytes,
            safetyScanPassed: true,
            extractionStatus: ExtractionStatus.NEEDS_OCR,
            pageCount: 1,
          },
        });
        return updated;
      }

      const extracted = await this.pdfExtractor.extractFromBuffer(buffer);
      const nextStatus = extracted.needsOcr
        ? ExtractionStatus.NEEDS_OCR
        : ExtractionStatus.COMPLETED;

      const updated = await this.prisma.sourceDocument.update({
        where: { id: doc.id },
        data: {
          storageUri: immutablePath,
          mimeType: scan.detectedMimeType,
          fileSizeBytes: scan.fileSizeBytes,
          safetyScanPassed: true,
          pageCount: extracted.pageCount,
          detectedLanguage: extracted.detectedLanguage,
          extractedText: extracted.fullText,
          extractedTables: extracted.tables as unknown as Prisma.InputJsonValue,
          usedOcr: false,
          extractionStatus: nextStatus,
          errorMessage: null,
        },
      });

      if (adminId) {
        await this.auditService.record({
          adminId,
          action: 'DOCUMENT_EXTRACTED',
          entityType: 'SOURCE_DOCUMENT',
          entityId: doc.id,
          metadata: {
            pageCount: extracted.pageCount,
            tableCount: extracted.tables.length,
            needsOcr: extracted.needsOcr,
            detectedLanguage: extracted.detectedLanguage,
          },
        });
      }

      return updated;
    } catch (err) {
      const message = err instanceof Error ? err.message : 'PDF extraction failed';
      this.logger.warn(`Document processing failed for ${doc.id}: ${message}`);
      await this.prisma.sourceDocument.update({
        where: { id: doc.id },
        data: {
          extractionStatus: ExtractionStatus.FAILED,
          errorMessage: message.slice(0, 400),
        },
      });
      await this.prisma.adminAlert.create({
        data: {
          sourceId: doc.sourceId,
          severity: 'WARNING',
          category: 'DOCUMENT_EXTRACTION_FAILED',
          message: `Document '${doc.fileName}' failed extraction: ${message.slice(0, 200)}`,
          metadata: { documentId: doc.id },
        },
      });
      throw err;
    }
  }

  /**
   * Validates, deduplicates, stores immutably, and extracts an admin-uploaded official document.
   */
  async ingestUploadedDocument(dto: ManualDocumentUploadDto, adminId: string) {
    assertSafeExternalHttpsUrl(dto.originalUrl);
    const source = await this.prisma.source.findUnique({ where: { id: dto.sourceId } });
    if (!source) {
      throw new NotFoundException(`Source '${dto.sourceId}' not found.`);
    }

    const buffer = Buffer.from(dto.contentBase64, 'base64');
    const scan = this.validator.assertSafeOrThrow(buffer, dto.declaredMimeType);

    const existing = await this.prisma.sourceDocument.findUnique({
      where: { sha256Hash: scan.sha256Hash },
    });
    if (existing) {
      return { deduplicated: true, document: existing };
    }

    const immutablePath = this.saveImmutableOriginal(buffer, scan.sha256Hash, scan.detectedMimeType);

    let pageCount: number | null = 1;
    let detectedLanguage: string | null = null;
    let extractedText: string | null = null;
    let extractedTables: Prisma.InputJsonValue | undefined;
    let extractionStatus: ExtractionStatus = ExtractionStatus.NEEDS_OCR;

    if (scan.detectedMimeType === 'application/pdf') {
      const extracted = await this.pdfExtractor.extractFromBuffer(buffer);
      pageCount = extracted.pageCount;
      detectedLanguage = extracted.detectedLanguage;
      extractedText = extracted.fullText;
      extractedTables = extracted.tables as unknown as Prisma.InputJsonValue;
      extractionStatus = extracted.needsOcr
        ? ExtractionStatus.NEEDS_OCR
        : ExtractionStatus.COMPLETED;
    }

    const created = await this.prisma.sourceDocument.create({
      data: {
        sourceId: source.id,
        originalUrl: dto.originalUrl.trim(),
        storageUri: immutablePath,
        fileName: dto.fileName.trim(),
        mimeType: scan.detectedMimeType,
        fileSizeBytes: scan.fileSizeBytes,
        sha256Hash: scan.sha256Hash,
        pageCount,
        detectedLanguage,
        extractedText,
        extractedTables,
        safetyScanPassed: true,
        usedOcr: false,
        extractionStatus,
      },
    });

    await this.auditService.record({
      adminId,
      action: 'DOCUMENT_UPLOADED_AND_EXTRACTED',
      entityType: 'SOURCE_DOCUMENT',
      entityId: created.id,
      metadata: {
        fileName: created.fileName,
        sha256Hash: created.sha256Hash,
        extractionStatus: created.extractionStatus,
      },
    });

    return { deduplicated: false, document: created };
  }

  private async loadOrDownloadBytes(
    originalUrl: string,
    storageUri: string | null,
  ): Promise<{ buffer: Buffer; declaredMime?: string }> {
    if (storageUri && fs.existsSync(storageUri)) {
      return { buffer: fs.readFileSync(storageUri) };
    }

    assertSafeExternalHttpsUrl(originalUrl);
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 25_000);
    try {
      const res = await fetch(originalUrl, {
        headers: { 'User-Agent': 'StudentHelper-OfficialDocumentFetcher/1.0' },
        signal: controller.signal,
      });
      clearTimeout(timer);
      if (!res.ok) {
        throw new BadRequestException(`Failed to download official document: HTTP ${res.status}`);
      }
      const contentLength = Number(res.headers.get('content-length') ?? 0);
      if (contentLength > MAX_DOCUMENT_BYTES) {
        throw new BadRequestException('Official document exceeds 25 MB maximum size limit.');
      }
      const arrayBuf = await res.arrayBuffer();
      return {
        buffer: Buffer.from(arrayBuf),
        declaredMime: res.headers.get('content-type') ?? undefined,
      };
    } catch (err) {
      clearTimeout(timer);
      throw err;
    }
  }

  private saveImmutableOriginal(buffer: Buffer, sha256Hash: string, mimeType: string): string {
    fs.mkdirSync(this.storageDir, { recursive: true });
    const ext =
      mimeType === 'application/pdf' ? 'pdf' : mimeType === 'image/png' ? 'png' : 'jpg';
    const filePath = path.join(this.storageDir, `${sha256Hash}.${ext}`);
    // Preserve original file untouched: write once if absent, never overwrite
    if (!fs.existsSync(filePath)) {
      fs.writeFileSync(filePath, buffer);
    }
    return filePath;
  }
}

@ApiTags('Documents Ingestion')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller({ path: 'documents-ingestion', version: '1' })
export class DocumentsIngestionController {
  constructor(private readonly service: DocumentsIngestionService) {}

  @Get()
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'List queued, extracted, needs-OCR, and failed official source documents' })
  list(@Query('status') status?: ExtractionStatus) {
    return this.service.listDocuments(status);
  }

  @Get(':id')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Inspect extracted text, tables, and metadata of a source document' })
  getById(@Param('id') id: string) {
    return this.service.getDocumentById(id);
  }

  @Post(':id/process')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Download, scan, and extract page-level text & tables from a PDF document' })
  process(@Param('id') id: string, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.service.processQueuedDocument(id, admin.id);
  }

  @Post('upload')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Upload an official PDF/image directly with security scan and extraction' })
  upload(@Body() dto: ManualDocumentUploadDto, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.service.ingestUploadedDocument(dto, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [DocumentsIngestionController],
  providers: [DocumentSecurityValidator, PdfExtractorService, DocumentsIngestionService],
  exports: [DocumentSecurityValidator, PdfExtractorService, DocumentsIngestionService],
})
export class DocumentsIngestionModule {}
