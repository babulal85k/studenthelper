import { CollectorType } from '@prisma/client';
import * as fs from 'fs';
import * as path from 'path';
import {
  CollectorContext,
  CompliantHttpFetcherPort,
} from '../src/modules/collectors/base/collector.interface';
import { CollectorRegistryService } from '../src/modules/collectors/base/collector-registry.service';
import { StatePolicePortalCollector } from '../src/modules/collectors/state-police/state-police.collector';
import { StatePscPortalCollector } from '../src/modules/collectors/state-psc/state-psc.collector';
import { StateTeachingPortalCollector } from '../src/modules/collectors/state-teaching/state-teaching.collector';

describe('Milestone 13: All-India States & UTs Coverage + State Collectors', () => {
  it('covers 100% of all 28 Indian States, 8 Union Territories, and Central (IN) in authorities.json', () => {
    const statesPath = path.resolve(__dirname, '../../shared/constants/states.json');
    const authPath = path.resolve(__dirname, '../../shared/constants/authorities.json');
    const states = JSON.parse(fs.readFileSync(statesPath, 'utf-8')) as Array<{
      code: string;
      name: string;
    }>;
    const authorities = JSON.parse(fs.readFileSync(authPath, 'utf-8')) as Array<{
      code: string;
      stateCode: string;
      officialWebsiteUrl: string;
    }>;

    expect(states).toHaveLength(37); // IN + 28 States + 8 UTs
    const coveredStates = new Set(authorities.map((a) => a.stateCode));
    const missingStates = states.filter((s) => !coveredStates.has(s.code)).map((s) => s.code);
    expect(missingStates).toEqual([]);

    for (const auth of authorities) {
      expect(auth.officialWebsiteUrl.startsWith('https://')).toBe(true);
    }
  });

  it('registers STATE_PSC_PORTAL, STATE_POLICE_PORTAL, and STATE_TEACHING_PORTAL in CollectorRegistryService', () => {
    const registry = new CollectorRegistryService();
    expect(
      registry.resolve('STATE_PSC_PORTAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)?.adapterKey,
    ).toBe('STATE_PSC_PORTAL');
    expect(
      registry.resolve('STATE_POLICE_PORTAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)?.adapterKey,
    ).toBe('STATE_POLICE_PORTAL');
    expect(
      registry.resolve('STATE_TEACHING_PORTAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)?.adapterKey,
    ).toBe('STATE_TEACHING_PORTAL');
  });

  it('parses State PSC, State Police, and State Teaching official portal fixtures with accurate state tags', async () => {
    const htmlFetcher = (links: string): CompliantHttpFetcherPort => ({
      fetchText: jest.fn(async () => ({
        status: 200,
        notModified: false,
        body: `<html><body><ul>${links}</ul></body></html>`,
        contentType: 'text/html',
        etag: null,
        lastModified: null,
      })),
    });

    // 1. State PSC (UPPSC)
    const pscRes = await new StatePscPortalCollector().collect(
      makeCtx(
        'UPPSC',
        'UP',
        'https://uppsc.up.nic.in/notices',
        htmlFetcher(
          `<li><a href="/notices/advt-pcs-2026.pdf">Advertisement No. A-1/2026 Combined State Upper Subordinate Services (PCS) Prelims Notification</a></li>`,
        ),
      ),
    );
    expect(pscRes.candidates).toHaveLength(1);
    expect(pscRes.candidates[0].stateCodes).toEqual(['UP']);
    expect(pscRes.candidates[0].documents.map((d) => d.url)).toEqual([
      'https://uppsc.up.nic.in/notices/advt-pcs-2026.pdf',
    ]);

    // 2. State Police (CG Police)
    const policeRes = await new StatePolicePortalCollector().collect(
      makeCtx(
        'CG_POLICE',
        'CG',
        'https://cgpolice.gov.in/recruitment',
        htmlFetcher(
          `<li><a href="/recruit/constable-pet-2026.pdf">CG Police Constable PET/PST Physical Test Admit Card & Schedule 2026</a></li>`,
        ),
      ),
    );
    expect(policeRes.candidates).toHaveLength(1);
    expect(policeRes.candidates[0].stateCodes).toEqual(['CG']);
    expect(policeRes.candidates[0].noticeType).toBe('ADMIT_CARD');

    // 3. State Teaching (CG School Education)
    const teachRes = await new StateTeachingPortalCollector().collect(
      makeCtx(
        'CG_EDU',
        'CG',
        'https://eduportal.cg.nic.in/notices',
        htmlFetcher(
          `<li><a href="/edu/lecturer-counselling-2026.pdf">Assistant Teacher & Lecturer Counselling Merit List and Document Verification 2026</a></li>`,
        ),
      ),
    );
    expect(teachRes.candidates).toHaveLength(1);
    expect(teachRes.candidates[0].stateCodes).toEqual(['CG']);
    expect(teachRes.candidates[0].title).toContain('Counselling');
  });
});

function makeCtx(
  authorityCode: string,
  stateCode: string,
  endpointUrl: string,
  fetcher: CompliantHttpFetcherPort,
): CollectorContext {
  return {
    sourceId: `src-${authorityCode.toLowerCase()}`,
    authorityCode,
    authorityName: `${authorityCode} Official Authority`,
    stateCode,
    sourceCategory: 'RECRUITMENT',
    endpointUrl,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
    fetcher,
  };
}
