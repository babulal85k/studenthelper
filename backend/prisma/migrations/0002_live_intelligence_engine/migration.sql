-- Step 1: Add DISCOVERED and UPDATED states to VerificationState enum (must commit before table defaults reference them)
ALTER TYPE "VerificationState" ADD VALUE IF NOT EXISTS 'DISCOVERED';
ALTER TYPE "VerificationState" ADD VALUE IF NOT EXISTS 'UPDATED';
