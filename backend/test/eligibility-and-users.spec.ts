import { NotFoundException } from '@nestjs/common';
import {
  calculateExactAge,
  evaluateDeterministicEligibility,
  parseIsoDate,
} from '../src/modules/eligibility/eligibility.engine';
import { EligibilityService } from '../src/modules/eligibility/eligibility.module';
import { UsersService } from '../src/modules/users/users.module';

describe('Deterministic Eligibility Engine & UsersService', () => {
  const baseRules = {
    recruitmentId: 'rec-cg-1',
    sourceNotificationUrl: 'https://psc.cg.gov.in/notice.pdf',
    cutoffDateIso: '2026-08-01',
    minAgeYears: 21,
    maxAgeYears: 30,
    categoryAgeRelaxations: { OBC_NCL: 3, SC: 5, ST: 5, PWBD: 10 },
    requiredQualificationLevel: 'GRADUATE' as const,
    requiredSubjects: ['Mathematics'],
    minMarksPercentage: 55,
    requiredDomicileStates: ['CG'],
    minExperienceYears: 1,
    qualificationCompletionCutoffIso: '2026-08-01',
  };

  it('computes exact age on leap year and cutoff boundaries', () => {
    const exact30 = calculateExactAge(parseIsoDate('1996-08-01')!, parseIsoDate('2026-08-01')!);
    expect(exact30).toEqual({ years: 30, months: 0, days: 0 });

    const overByOneDay = calculateExactAge(parseIsoDate('1996-07-31')!, parseIsoDate('2026-08-01')!);
    expect(overByOneDay).toEqual({ years: 30, months: 0, days: 1 });
  });

  it('returns ELIGIBLE when all criteria match and NOT_ELIGIBLE when age exceeds base limit without relaxation', () => {
    const ok = evaluateDeterministicEligibility(
      {
        dateOfBirthIso: '1999-05-10',
        highestQualification: 'B.Tech Computer Science',
        subjects: ['Mathematics', 'Physics'],
        marksPercentage: 72,
        qualificationCompletedDateIso: '2021-06-15',
        category: 'GENERAL',
        domicileStateCode: 'CG',
        experienceYears: 2,
      },
      baseRules,
    );
    expect(ok.decision).toBe('ELIGIBLE');
    expect(ok.missingInformation).toEqual([]);

    const overGeneral = evaluateDeterministicEligibility(
      {
        dateOfBirthIso: '1995-01-01',
        highestQualification: 'Graduate',
        subjects: ['Mathematics'],
        marksPercentage: 70,
        qualificationCompletedDateIso: '2020-06-01',
        category: 'GENERAL',
        domicileStateCode: 'CG',
        experienceYears: 2,
      },
      baseRules,
    );
    expect(overGeneral.decision).toBe('NOT_ELIGIBLE');

    const withObc = evaluateDeterministicEligibility(
      {
        dateOfBirthIso: '1995-01-01',
        highestQualification: 'Graduate',
        subjects: ['Mathematics'],
        marksPercentage: 70,
        qualificationCompletedDateIso: '2020-06-01',
        category: 'OBC_NCL',
        domicileStateCode: 'CG',
        experienceYears: 2,
      },
      baseRules,
    );
    expect(withObc.decision).toBe('ELIGIBLE');
  });

  it('returns NEEDS_VERIFICATION if category is omitted when age relaxation could qualify candidate', () => {
    const res = evaluateDeterministicEligibility(
      {
        dateOfBirthIso: '1994-08-01',
        highestQualification: 'Graduate',
        subjects: ['Mathematics'],
        marksPercentage: 65,
        qualificationCompletedDateIso: '2020-06-01',
        domicileStateCode: 'CG',
        experienceYears: 1.5,
      },
      baseRules,
    );
    expect(res.decision).toBe('NEEDS_VERIFICATION');
    expect(res.missingInformation.some((m) => m.includes('Category'))).toBe(true);
  });

  it('EligibilityService loads verified rules from Prisma and rejects unverified/missing recruitment', async () => {
    const prismaMock = {
      recruitment: {
        findFirst: jest
          .fn()
          .mockResolvedValueOnce(null)
          .mockResolvedValueOnce({
            id: 'rec-pub-1',
            ageRules: [{ minAgeYears: 18, maxAgeYears: 30, cutoffDate: new Date('2026-08-01') }],
            ageRelaxations: [{ categoryCode: 'SC', relaxationYears: 5 }],
            qualificationRules: [{ requiredLevel: 'Graduate', requiredStream: null, minPercentage: 50, completionDate: null }],
            eligibilityRules: [{ cutoffDate: new Date('2026-08-01'), domicileState: null, experienceReq: null, otherNotes: null }],
            states: [{ stateCode: 'IN' }],
            officialLinks: [{ linkType: 'NOTIFICATION', url: 'https://ssc.gov.in/notice.pdf' }],
          }),
      },
    };

    const service = new EligibilityService(prismaMock as never);
    await expect(service.evaluate({ recruitmentId: 'missing' })).rejects.toThrow(NotFoundException);

    const result = await service.evaluate({
      recruitmentId: 'rec-pub-1',
      dateOfBirthIso: '2000-01-01',
      highestQualification: 'Bachelor of Science',
      marksPercentage: 65,
      qualificationCompletedDateIso: '2022-05-01',
      category: 'GENERAL',
    });
    expect(result.decision).toBe('ELIGIBLE');
    expect(result.sourceNotificationUrl).toBe('https://ssc.gov.in/notice.pdf');
  });

  it('UsersService supports account export and permanent deletion without vault storage', async () => {
    const prismaMock = {
      user: {
        upsert: jest.fn().mockResolvedValue({ id: 'u1', firebaseUid: 'fb-1' }),
        findUnique: jest.fn().mockResolvedValue({
          id: 'u1',
          firebaseUid: 'fb-1',
          profile: { fullName: 'Aarav' },
          savedRecruitments: [],
          applications: [],
        }),
        delete: jest.fn().mockResolvedValue({ id: 'u1' }),
      },
    };

    const usersService = new UsersService(prismaMock as never);
    const exported = await usersService.exportUserData({ uid: 'fb-1', email: 'a@example.com' });
    expect(exported.note).toContain('encrypted locally');
    expect(exported.account?.id).toBe('u1');

    const deleted = await usersService.deleteAccount({ uid: 'fb-1' });
    expect(deleted).toEqual({ deleted: true, userId: 'u1' });
    expect(prismaMock.user.delete).toHaveBeenCalledWith({ where: { id: 'u1' } });
  });
});
