import { Controller, Get, Injectable, Module, Query } from '@nestjs/common';
import { ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { PrismaService } from '../../prisma/prisma.service';

@Injectable()
export class StatesService {
  constructor(private readonly prisma: PrismaService) {}

  async findAll(includeUnionTerritories = true) {
    return this.prisma.state.findMany({
      where: includeUnionTerritories ? undefined : { isUnionTerritory: false },
      orderBy: { name: 'asc' },
    });
  }
}

@ApiTags('States')
@Controller({ path: 'states', version: '1' })
export class StatesController {
  constructor(private readonly statesService: StatesService) {}

  @Get()
  @ApiOperation({ summary: 'List Indian states and union territories' })
  @ApiQuery({ name: 'includeUnionTerritories', required: false, type: Boolean })
  findAll(@Query('includeUnionTerritories') includeUT?: string) {
    const flag = includeUT !== 'false';
    return this.statesService.findAll(flag);
  }
}

@Module({
  controllers: [StatesController],
  providers: [StatesService],
  exports: [StatesService],
})
export class StatesModule {}
