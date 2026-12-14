import { BadRequestException, Body, Controller, Injectable, Logger, Module, Post } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { IsIn, IsObject, IsOptional, IsString, MaxLength } from 'class-validator';

const FORBIDDEN_ANALYTICS_KEYS = [
  'document',
  'vault',
  'certificate',
  'ocr',
  'aadhaar',
  'pan',
  'base64',
  'imagebytes',
  'pdfbytes',
  'filename',
  'dob',
  'email',
  'phone',
  'password',
  'token',
];

const AADHAAR_PATTERN = /\b\d{4}\s?\d{4}\s?\d{4}\b/;
const PAN_PATTERN = /\b[A-Z]{5}\d{4}[A-Z]\b/;

export function assertPrivacySafeAnalyticsPayload(
  eventName: string,
  properties?: Record<string, unknown>,
): void {
  const lowerEvent = eventName.toLowerCase();
  if (FORBIDDEN_ANALYTICS_KEYS.some((k) => lowerEvent.includes(k))) {
    throw new BadRequestException(
      `Analytics privacy violation: event '${eventName}' references restricted personal/document data.`,
    );
  }

  if (!properties) return;

  for (const [key, value] of Object.entries(properties)) {
    const lowerKey = key.toLowerCase();
    if (FORBIDDEN_ANALYTICS_KEYS.some((k) => lowerKey.includes(k))) {
      throw new BadRequestException(
        `Analytics privacy violation: property '${key}' is forbidden (no personal documents or PII in analytics).`,
      );
    }
    if (typeof value === 'string') {
      if (value.length > 200) {
        throw new BadRequestException(
          `Analytics privacy violation: property '${key}' exceeds safe telemetry length.`,
        );
      }
      if (AADHAAR_PATTERN.test(value) || PAN_PATTERN.test(value)) {
        throw new BadRequestException(
          `Analytics privacy violation: property '${key}' contains sensitive identity number pattern.`,
        );
      }
    }
  }
}

export class AnalyticsEventDto {
  @IsString()
  @MaxLength(64)
  eventName!: string;

  @IsIn(['ANDROID', 'WEB'])
  platform!: 'ANDROID' | 'WEB';

  @IsOptional()
  @IsObject()
  properties?: Record<string, string | number | boolean>;
}

@Injectable()
export class AnalyticsService {
  private readonly logger = new Logger(AnalyticsService.name);

  recordEvent(dto: AnalyticsEventDto) {
    assertPrivacySafeAnalyticsPayload(dto.eventName, dto.properties);
    this.logger.log(
      JSON.stringify({
        event: 'telemetry_event',
        platform: dto.platform,
        name: dto.eventName,
        properties: dto.properties ?? {},
      }),
    );
    return { accepted: true, eventName: dto.eventName };
  }
}

@ApiTags('Analytics')
@Controller('analytics')
export class AnalyticsController {
  constructor(private readonly service: AnalyticsService) {}

  @Post('events')
  @Throttle({ default: { limit: 60, ttl: 60_000 } })
  @ApiOperation({
    summary: 'Record privacy-safe anonymous telemetry (strictly rejects document contents and PII)',
  })
  record(@Body() dto: AnalyticsEventDto) {
    return this.service.recordEvent(dto);
  }
}

@Module({
  controllers: [AnalyticsController],
  providers: [AnalyticsService],
  exports: [AnalyticsService],
})
export class AnalyticsModule {}
