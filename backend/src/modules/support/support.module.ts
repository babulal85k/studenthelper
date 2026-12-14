import { Body, Controller, Injectable, Module, Post } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { IsEmail, IsString, MaxLength, MinLength } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';

export class CreateSupportTicketDto {
  @IsEmail()
  email!: string;

  @IsString()
  @MinLength(4)
  @MaxLength(160)
  subject!: string;

  @IsString()
  @MinLength(10)
  @MaxLength(3000)
  message!: string;
}

@Injectable()
export class SupportService {
  constructor(private readonly prisma: PrismaService) {}

  async createTicket(dto: CreateSupportTicketDto) {
    const ticket = await this.prisma.supportTicket.create({
      data: {
        email: dto.email.trim().toLowerCase(),
        subject: dto.subject.trim(),
        message: dto.message.trim(),
        status: 'OPEN',
      },
    });
    return {
      id: ticket.id,
      status: ticket.status,
      createdAtIso: ticket.createdAt.toISOString(),
    };
  }
}

@ApiTags('Support')
@Controller('support')
export class SupportController {
  constructor(private readonly service: SupportService) {}

  @Post('tickets')
  @Throttle({ default: { limit: 10, ttl: 60_000 } })
  @ApiOperation({ summary: 'Submit a recruitment correction report or student support ticket' })
  create(@Body() dto: CreateSupportTicketDto) {
    return this.service.createTicket(dto);
  }
}

@Module({
  controllers: [SupportController],
  providers: [SupportService],
  exports: [SupportService],
})
export class SupportModule {}
