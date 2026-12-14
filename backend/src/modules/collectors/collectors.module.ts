import { Controller, Get, Module, Param, Post, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { AdminRbacGuard, FirebaseAuthGuard, RequirePermissions } from '../auth/auth.guards';
import { CollectorRegistryService } from './base/collector-registry.service';
import { CollectorRunnerService } from './base/collector-runner.service';
import { CompliantHttpFetcher } from './base/http-fetch.client';

@ApiTags('Collectors')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller({ path: 'collectors', version: '1' })
export class CollectorsController {
  constructor(
    private readonly runner: CollectorRunnerService,
    private readonly registry: CollectorRegistryService,
  ) {}

  @Get('adapters')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'List active in-memory source collector adapters' })
  listRegisteredAdapters() {
    return this.registry.listRegisteredKeys();
  }

  @Post('sources/:id/run')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Run idempotent collection for a registered official source' })
  runOne(@Param('id') id: string) {
    return this.runner.runSource(id);
  }

  @Post('run-due')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Run all enabled official sources whose schedule interval is due' })
  runDue() {
    return this.runner.runDueSources();
  }
}

@Module({
  controllers: [CollectorsController],
  providers: [CompliantHttpFetcher, CollectorRegistryService, CollectorRunnerService],
  exports: [CompliantHttpFetcher, CollectorRegistryService, CollectorRunnerService],
})
export class CollectorsModule {}
