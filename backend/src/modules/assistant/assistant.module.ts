import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  Injectable,
  Logger,
  Module,
  Param,
  Post,
} from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { IsOptional, IsString, MaxLength, MinLength } from 'class-validator';
import { randomUUID } from 'crypto';
import { PrismaService } from '../../prisma/prisma.service';

export class AssistantChatRequestDto {
  @IsString()
  @MinLength(2)
  @MaxLength(1500)
  message!: string;

  @IsOptional()
  @IsString()
  recruitmentId?: string;

  @IsOptional()
  @IsString()
  languageCode?: string;

  @IsOptional()
  @IsString()
  conversationId?: string;
}

export interface AssistantCitationDto {
  title: string;
  authorityName: string;
  url: string;
}

export interface AssistantChatResponseDto {
  conversationId: string;
  answer: string;
  verifiedFactsNote: string;
  citations: AssistantCitationDto[];
  provider: string;
  disclaimer: string;
}

interface ConversationTurn {
  role: 'user' | 'assistant';
  content: string;
}

@Injectable()
export class AssistantService {
  private readonly logger = new Logger(AssistantService.name);
  private readonly conversations = new Map<string, ConversationTurn[]>();

  constructor(private readonly prisma: PrismaService) {}

  async chat(dto: AssistantChatRequestDto): Promise<AssistantChatResponseDto> {
    const startedAt = Date.now();
    const message = dto.message.trim();
    if (!message) {
      throw new BadRequestException('Message cannot be empty.');
    }

    const conversationId = dto.conversationId?.trim() || randomUUID();
    const languageCode = dto.languageCode?.trim() || 'en';
    const history = this.conversations.get(conversationId) ?? [];

    // Guardrail 1: Never claim to submit applications on behalf of a candidate
    if (/(submit|fill|apply).{0,25}(my|for me|form|application)/i.test(message)) {
      const refusal =
        'ExamSaathi cannot submit or fill government applications on your behalf. ' +
        'You must complete registration and fee payment directly on the official recruiting authority website. ' +
        'I can help explain the application steps, required photograph/signature specifications, or link you to the verified official portal.';
      this.appendHistory(conversationId, message, refusal);
      return {
        conversationId,
        answer: refusal,
        verifiedFactsNote: 'Platform Policy: Applications are submitted exclusively on official government portals.',
        citations: [],
        provider: 'policy_guard',
        disclaimer: ASSISTANT_DISCLAIMER,
      };
    }

    // Guardrail 2: Private document vault isolation
    if (/(read|open|access|scan|upload).{0,25}(my vault|my aadhaar|my pan|my certificate|private document)/i.test(message)) {
      const privacyReply =
        'ExamSaathi AI does not have access to your local encrypted Document Vault. ' +
        'Your certificates remain encrypted on your device using Android Keystore AES-256-GCM. ' +
        'Use the offline Photo Studio, Document Scanner, or PDF Workstation directly for private files.';
      this.appendHistory(conversationId, message, privacyReply);
      return {
        conversationId,
        answer: privacyReply,
        verifiedFactsNote: 'Privacy Policy: AI assistant has zero automatic access to private student documents.',
        citations: [],
        provider: 'privacy_guard',
        disclaimer: ASSISTANT_DISCLAIMER,
      };
    }

    // Retrieve verified official records from PostgreSQL (RAG grounding)
    const { contextLines, citations, verifiedFactsNote } = await this.retrieveOfficialContext(
      message,
      dto.recruitmentId,
    );

    const provider = (process.env.AI_MODEL_PROVIDER || 'deterministic_rag').toLowerCase();
    let answer: string;
    let activeProvider = 'deterministic_rag';

    if (provider === 'gemini' && process.env.GEMINI_API_KEY) {
      const generated = await this.callGeminiProvider(message, contextLines, languageCode, history);
      if (generated) {
        answer = generated;
        activeProvider = 'gemini';
      } else {
        answer = this.buildGroundedFallbackAnswer(message, contextLines, citations, languageCode);
      }
    } else if (provider === 'openai_compatible' && process.env.AI_API_KEY && process.env.AI_API_BASE_URL) {
      const generated = await this.callOpenAiCompatibleProvider(message, contextLines, languageCode, history);
      if (generated) {
        answer = generated;
        activeProvider = 'openai_compatible';
      } else {
        answer = this.buildGroundedFallbackAnswer(message, contextLines, citations, languageCode);
      }
    } else {
      answer = this.buildGroundedFallbackAnswer(message, contextLines, citations, languageCode);
    }

    this.appendHistory(conversationId, message, answer);

    this.logger.log(
      JSON.stringify({
        event: 'assistant_usage',
        provider: activeProvider,
        languageCode,
        citationCount: citations.length,
        latencyMs: Date.now() - startedAt,
        hasRecruitmentContext: Boolean(dto.recruitmentId),
      }),
    );

    return {
      conversationId,
      answer,
      verifiedFactsNote,
      citations,
      provider: activeProvider,
      disclaimer: ASSISTANT_DISCLAIMER,
    };
  }

  clearConversation(conversationId: string) {
    this.conversations.delete(conversationId);
    return { cleared: true, conversationId };
  }

  private appendHistory(conversationId: string, userMsg: string, assistantMsg: string) {
    const existing = this.conversations.get(conversationId) ?? [];
    const next = [...existing, { role: 'user' as const, content: userMsg }, { role: 'assistant' as const, content: assistantMsg }];
    // Keep last 12 turns per session to bound memory
    this.conversations.set(conversationId, next.slice(-12));
  }

  private async retrieveOfficialContext(
    message: string,
    recruitmentId?: string,
  ): Promise<{
    contextLines: string[];
    citations: AssistantCitationDto[];
    verifiedFactsNote: string;
  }> {
    const citations: AssistantCitationDto[] = [];
    const contextLines: string[] = [];

    try {
      const recruitments = recruitmentId
        ? await this.prisma.recruitment.findMany({
            where: {
              id: recruitmentId,
              deletedAt: null,
              verificationState: { in: ['VERIFIED', 'PUBLISHED'] },
            },
            include: {
              authority: true,
              dates: true,
              vacancyTotals: true,
              ageRules: true,
              qualificationRules: true,
              applicationFees: true,
              selectionStages: { orderBy: { stageOrder: 'asc' } },
              recruitmentDocuments: true,
              officialLinks: true,
            },
            take: 1,
          })
        : await this.prisma.recruitment.findMany({
            where: {
              deletedAt: null,
              verificationState: { in: ['VERIFIED', 'PUBLISHED'] },
              OR: this.extractKeywords(message).map((kw) => ({
                title: { contains: kw, mode: 'insensitive' as const },
              })),
            },
            include: {
              authority: true,
              dates: true,
              vacancyTotals: true,
              ageRules: true,
              qualificationRules: true,
              applicationFees: true,
              selectionStages: { orderBy: { stageOrder: 'asc' } },
              recruitmentDocuments: true,
              officialLinks: true,
            },
            take: 3,
          });

      for (const rec of recruitments) {
        const officialUrl =
          rec.officialLinks.find((l) => l.linkType === 'NOTIFICATION')?.url ??
          rec.officialLinks[0]?.url ??
          rec.authority.officialWebsiteUrl;

        citations.push({
          title: `${rec.title} (${rec.referenceNumber})`,
          authorityName: rec.authority.name,
          url: officialUrl,
        });

        const totalVacancies = rec.vacancyTotals.reduce((acc, v) => acc + v.totalCount, 0);
        const ageRule = rec.ageRules[0];
        const qual = rec.qualificationRules[0];
        const closingDate = rec.dates.find((d) => d.dateType === 'APPLICATION_CLOSING')?.eventDate;

        contextLines.push(
          [
            `VERIFIED RECORD: ${rec.title} | Ref: ${rec.referenceNumber} | Authority: ${rec.authority.name} (${rec.authority.code})`,
            totalVacancies > 0 ? `Vacancies: ${totalVacancies}` : 'Vacancies: Not structured — check official PDF',
            ageRule
              ? `Age Limit: ${ageRule.minAgeYears}-${ageRule.maxAgeYears} years (cutoff ${ageRule.cutoffDate.toISOString().slice(0, 10)})`
              : 'Age Limit: Check official notification',
            qual ? `Qualification: ${qual.requiredLevel}` : 'Qualification: Check official notification',
            closingDate ? `Closing Date: ${closingDate.toISOString().slice(0, 10)}` : 'Closing Date: Unavailable',
            rec.selectionStages.length > 0
              ? `Selection Stages: ${rec.selectionStages.map((s) => s.stageName).join(' -> ')}`
              : null,
            rec.recruitmentDocuments.length > 0
              ? `Document Specs: ${rec.recruitmentDocuments.map((d) => `${d.label} (${d.widthPx ?? '?'}x${d.heightPx ?? '?'}px, ${d.minSizeKb ?? '?'}-${d.maxSizeKb ?? '?'}KB)`).join('; ')}`
              : null,
            `Official Link: ${officialUrl}`,
          ]
            .filter(Boolean)
            .join('\n'),
        );
      }
    } catch {
      // If DB is unavailable during dev/offline mode, stay honest rather than inventing facts
    }

    const verifiedFactsNote =
      citations.length > 0
        ? `Grounded in ${citations.length} human-verified official recruitment record(s). Guidance beyond cited fields is general assistance only.`
        : 'No matching verified recruitment record was found in the database for this query. Do not treat general guidance as an official notification.';

    return { contextLines, citations, verifiedFactsNote };
  }

  private extractKeywords(message: string): string[] {
    const stop = new Set(['what', 'when', 'where', 'which', 'how', 'for', 'the', 'and', 'with', 'about', 'exam', 'job']);
    const words = message
      .toLowerCase()
      .replace(/[^a-z0-9\s]/g, ' ')
      .split(/\s+/)
      .filter((w) => w.length >= 3 && !stop.has(w))
      .slice(0, 5);
    return words.length > 0 ? words : [message.slice(0, 24)];
  }

  private buildGroundedFallbackAnswer(
    message: string,
    contextLines: string[],
    citations: AssistantCitationDto[],
    languageCode: string,
  ): string {
    if (contextLines.length > 0) {
      return [
        `Verified Official Facts Found (${citations.length} source${citations.length === 1 ? '' : 's'}):`,
        '',
        contextLines.join('\n\n'),
        '',
        'General Guidance:',
        '- Always verify final eligibility using ExamSaathi’s deterministic Eligibility Checker and the linked official PDF notification.',
        '- Use the offline Photo & Signature Studio or PDF Workstation to match exact pixel and KB limits before uploading to the official portal.',
        languageCode !== 'en'
          ? `- Requested language '${languageCode}': connect a configured server-side AI provider (GEMINI_API_KEY / AI_API_KEY) for full regional-language prose while keeping numeric rules verbatim.`
          : '',
      ]
        .filter(Boolean)
        .join('\n');
    }

    if (/(photo|signature|resize|compress|pdf|scan|kb|pixel)/i.test(message)) {
      return [
        'Verified Document Preparation Guidance:',
        '1. Open Tools -> Photo & Signature Studio on Android for offline cropping, resizing, background replacement, and exact KB compression (JPEG/PNG/WebP).',
        '2. Use Recruitment Preset mode when a verified recruitment provides official document specifications, or Custom mode to enter exact width, height, and KB limits from the official notice.',
        '3. Use Document Scanner for multi-page certificate scans with perspective correction and PDF Workstation to merge/compress PDFs locally without uploading certificates.',
      ].join('\n');
    }

    if (/(eligib|age|relaxation|qualification|cutoff)/i.test(message)) {
      return [
        'Eligibility Guidance:',
        'ExamSaathi does not use AI guesses to decide eligibility. Open the Eligibility Checker (Profile -> Eligibility on Android, or /eligibility on Web) to run deterministic calendar-age, cutoff-date, category-relaxation, qualification, and domicile rules.',
        'Information for a specific recruitment was not found in our verified records for this query — please search the Jobs tab or verify directly on the official authority portal.',
      ].join('\n');
    }

    return [
      'I could not find a verified recruitment record matching your question in the current ExamSaathi database, so I will not invent dates, vacancy counts, or fees.',
      '',
      'Here is how I can help right away:',
      '- Paste or select a verified recruitment from the Jobs tab to summarize its official dates, fees, stages, and document specs.',
      '- Use the deterministic Eligibility Checker for age and qualification checks.',
      '- Ask about photo/signature preparation, document scanning, or PDF compression steps.',
    ].join('\n');
  }

  private async callGeminiProvider(
    message: string,
    contextLines: string[],
    languageCode: string,
    history: ConversationTurn[],
  ): Promise<string | null> {
    try {
      const model = process.env.AI_MODEL_NAME || 'gemini-2.0-flash';
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(process.env.GEMINI_API_KEY!)}`;
      const systemPrompt = this.buildSystemPrompt(contextLines, languageCode);
      const contents = [
        ...history.map((h) => ({
          role: h.role === 'assistant' ? 'model' : 'user',
          parts: [{ text: h.content }],
        })),
        { role: 'user', parts: [{ text: message }] },
      ];
      const res = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: systemPrompt }] },
          contents,
          generationConfig: { temperature: 0.2, maxOutputTokens: 700 },
        }),
      });
      if (!res.ok) return null;
      const json = (await res.json()) as {
        candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      };
      return json.candidates?.[0]?.content?.parts?.[0]?.text?.trim() ?? null;
    } catch {
      return null;
    }
  }

  private async callOpenAiCompatibleProvider(
    message: string,
    contextLines: string[],
    languageCode: string,
    history: ConversationTurn[],
  ): Promise<string | null> {
    try {
      const baseUrl = process.env.AI_API_BASE_URL!.replace(/\/$/, '');
      const model = process.env.AI_MODEL_NAME || 'gpt-4o-mini';
      const res = await fetch(`${baseUrl}/chat/completions`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${process.env.AI_API_KEY}`,
        },
        body: JSON.stringify({
          model,
          temperature: 0.2,
          messages: [
            { role: 'system', content: this.buildSystemPrompt(contextLines, languageCode) },
            ...history,
            { role: 'user', content: message },
          ],
        }),
      });
      if (!res.ok) return null;
      const json = (await res.json()) as {
        choices?: Array<{ message?: { content?: string } }>;
      };
      return json.choices?.[0]?.message?.content?.trim() ?? null;
    } catch {
      return null;
    }
  }

  private buildSystemPrompt(contextLines: string[], languageCode: string): string {
    return [
      'You are ExamSaathi Assistant helping Indian government exam candidates.',
      'STRICT RULES:',
      '1. Distinguish Verified Official Facts from general interpretation.',
      '2. NEVER invent vacancy counts, fees, deadlines, or age limits.',
      '3. If information is missing from the Verified Context below, explicitly state it is unavailable.',
      '4. NEVER claim to submit applications or issue an official eligibility guarantee.',
      '5. Preserve all numeric eligibility numbers verbatim.',
      `6. Respond clearly in language code '${languageCode}'.`,
      '',
      contextLines.length > 0
        ? `VERIFIED OFFICIAL CONTEXT:\n${contextLines.join('\n\n')}`
        : 'VERIFIED OFFICIAL CONTEXT: None found for this query.',
    ].join('\n');
  }
}

export const ASSISTANT_DISCLAIMER =
  'AI guidance is informational only and does not replace official recruitment notices or deterministic eligibility verification.';

@ApiTags('AI ExamSaathi Assistant')
@Controller('assistant')
export class AssistantController {
  constructor(private readonly service: AssistantService) {}

  @Post('chat')
  @Throttle({ default: { limit: 20, ttl: 60_000 } })
  @ApiOperation({ summary: 'Ask ExamSaathi RAG Assistant with official citations and strict factual guardrails' })
  chat(@Body() dto: AssistantChatRequestDto) {
    return this.service.chat(dto);
  }

  @Delete('conversations/:conversationId')
  @ApiOperation({ summary: 'Clear conversation history for an assistant session' })
  clear(@Param('conversationId') conversationId: string) {
    return this.service.clearConversation(conversationId);
  }
}

@Module({
  controllers: [AssistantController],
  providers: [AssistantService],
  exports: [AssistantService],
})
export class AssistantModule {}
