import {
  Body,
  Controller,
  Get,
  Injectable,
  Module,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiQuery, ApiTags } from '@nestjs/swagger';
import { IsBoolean, IsOptional, IsString, IsUrl, Length } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AdminRbacGuard, FirebaseAuthGuard, RequirePermissions } from '../auth/auth.guards';

export class CreateAuthorityDto {
  @ApiProperty({ example: 'CGPSC' })
  @IsString()
  @Length(2, 32)
  code!: string;

  @ApiProperty({ example: 'Chhattisgarh Public Service Commission' })
  @IsString()
  @Length(3, 180)
  name!: string;

  @ApiProperty({ example: 'STATE_PSC' })
  @IsString()
  category!: string;

  @ApiProperty({ example: 'CG' })
  @IsString()
  @Length(2, 4)
  stateCode!: string;

  @ApiProperty({ example: 'https://psc.cg.gov.in' })
  @IsUrl({ protocols: ['https'], require_protocol: true })
  officialWebsiteUrl!: string;

  @ApiProperty({ required: false, default: true })
  @IsOptional()
  @IsBoolean()
  isActive?: boolean;
}

@Injectable()
export class AuthorityService {
  constructor(private readonly prisma: PrismaService) {}

  async list(stateCode?: string, category?: string) {
    return this.prisma.recruitmentAuthority.findMany({
      where: {
        isActive: true,
        ...(stateCode ? { stateCode } : {}),
        ...(category ? { category } : {}),
      },
      orderBy: { name: 'asc' },
    });
  }

  async register(dto: CreateAuthorityDto) {
    const normalizedCode = dto.code.trim().toUpperCase();
    return this.prisma.recruitmentAuthority.upsert({
      where: { code: normalizedCode },
      update: {
        name: dto.name.trim(),
        category: dto.category.trim(),
        stateCode: dto.stateCode.trim().toUpperCase(),
        officialWebsiteUrl: dto.officialWebsiteUrl.trim(),
        isActive: dto.isActive ?? true,
      },
      create: {
        code: normalizedCode,
        name: dto.name.trim(),
        category: dto.category.trim(),
        stateCode: dto.stateCode.trim().toUpperCase(),
        officialWebsiteUrl: dto.officialWebsiteUrl.trim(),
        isActive: dto.isActive ?? true,
      },
    });
  }
}

@ApiTags('Authorities')
@Controller({ path: 'authorities', version: '1' })
export class AuthorityController {
  constructor(private readonly authorityService: AuthorityService) {}

  @Get()
  @ApiOperation({ summary: 'List central and state recruitment authorities' })
  @ApiQuery({ name: 'state', required: false })
  @ApiQuery({ name: 'category', required: false })
  list(@Query('state') state?: string, @Query('category') category?: string) {
    return this.authorityService.list(state, category);
  }

  @Post()
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('authority:manage')
  @ApiOperation({ summary: 'Register or update an official recruitment authority (Admin)' })
  register(@Body() dto: CreateAuthorityDto) {
    return this.authorityService.register(dto);
  }
}

@Module({
  controllers: [AuthorityController],
  providers: [AuthorityService],
  exports: [AuthorityService],
})
export class AuthorityModule {}
