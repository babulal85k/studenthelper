import { Injectable } from '@nestjs/common';
import { CollectorType } from '@prisma/client';
import { ApprovedNewsRssCollector } from '../approved-news/approved-news.collector';
import { CgVyapamOfficialCollector } from '../cg-vyapam/cg-vyapam.collector';
import { CgpscOfficialCollector } from '../cgpsc/cgpsc.collector';
import { MpesbOfficialCollector } from '../mpesb/mpesb.collector';
import { MppscOfficialCollector } from '../mppsc/mppsc.collector';
import { PibOfficialRssCollector } from '../pib/pib.collector';
import { RrbOfficialCollector } from '../rrb/rrb.collector';
import { SscOfficialCollector } from '../ssc/ssc.collector';
import { StatePolicePortalCollector } from '../state-police/state-police.collector';
import { StatePscPortalCollector } from '../state-psc/state-psc.collector';
import { StateTeachingPortalCollector } from '../state-teaching/state-teaching.collector';
import {
  BankingPortalCollector,
  DefencePortalCollector,
  EngineeringTechnicalPortalCollector,
  ForestDeptPortalCollector,
  HealthDeptPortalCollector,
  StateSscPortalCollector,
} from '../nationwide/nationwide-sector.collectors';
import { UpscOfficialCollector } from '../upsc/upsc.collector';
import { SourceCollectorAdapter } from './collector.interface';
import {
  GenericOfficialApiCollectorAdapter,
  GenericPortalMonitorCollectorAdapter,
  GenericRssCollectorAdapter,
} from './generic-adapters';

@Injectable()
export class CollectorRegistryService {
  private readonly adaptersByKey = new Map<string, SourceCollectorAdapter>();
  private readonly fallbackByType = new Map<CollectorType, SourceCollectorAdapter>();

  constructor() {
    const rss = new GenericRssCollectorAdapter('RSS_ATOM');
    const api = new GenericOfficialApiCollectorAdapter('OFFICIAL_API');
    const portal = new GenericPortalMonitorCollectorAdapter(
      'AUTHORIZED_WEBSITE_MONITOR',
      CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    );
    const docFeed = new GenericPortalMonitorCollectorAdapter(
      'AUTHORIZED_DOCUMENT_FEED',
      CollectorType.AUTHORIZED_DOCUMENT_FEED,
    );

    // Register generic protocol adapters
    this.register(rss);
    this.register(api);
    this.register(portal);
    this.register(docFeed);

    // Register Milestone 4 official government & news adapters
    this.register(new SscOfficialCollector());
    this.register(new UpscOfficialCollector());
    this.register(new RrbOfficialCollector());
    this.register(new CgVyapamOfficialCollector());
    this.register(new CgpscOfficialCollector());
    this.register(new MpesbOfficialCollector());
    this.register(new MppscOfficialCollector());
    this.register(new PibOfficialRssCollector());
    this.register(new ApprovedNewsRssCollector());

    // Register Milestone 13 all-India State PSC, State Police & State Teaching adapters
    this.register(new StatePscPortalCollector());
    this.register(new StatePolicePortalCollector());
    this.register(new StateTeachingPortalCollector());

    // Register nationwide multi-sector examination adapters
    this.register(new BankingPortalCollector());
    this.register(new DefencePortalCollector());
    this.register(new StateSscPortalCollector());
    this.register(new ForestDeptPortalCollector());
    this.register(new HealthDeptPortalCollector());
    this.register(new EngineeringTechnicalPortalCollector());

    this.fallbackByType.set(CollectorType.RSS, rss);
    this.fallbackByType.set(CollectorType.OFFICIAL_API, api);
    this.fallbackByType.set(CollectorType.AUTHORIZED_WEBSITE_MONITOR, portal);
    this.fallbackByType.set(CollectorType.AUTHORIZED_DOCUMENT_FEED, docFeed);
  }

  register(adapter: SourceCollectorAdapter): void {
    this.adaptersByKey.set(adapter.adapterKey.toUpperCase(), adapter);
  }

  resolve(adapterKey: string, collectorType: CollectorType): SourceCollectorAdapter | null {
    if (collectorType === CollectorType.MANUAL_UPLOAD) {
      return null;
    }
    const exact = this.adaptersByKey.get(adapterKey.trim().toUpperCase());
    if (exact) return exact;
    return this.fallbackByType.get(collectorType) ?? null;
  }

  listRegisteredKeys(): Array<{ adapterKey: string; collectorType: CollectorType }> {
    return Array.from(this.adaptersByKey.values()).map((a) => ({
      adapterKey: a.adapterKey,
      collectorType: a.collectorType,
    }));
  }
}
