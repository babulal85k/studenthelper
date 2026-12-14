/**
 * Bootstraps a Firebase Auth user as a StudentHelper SUPER_ADMIN:
 * 1. Finds (or creates if password provided) the user in Firebase Auth (`studenthelper-b6a8e`).
 * 2. Sets Firebase custom claim `{ admin: true, role: 'SUPER_ADMIN' }` (for firestore.rules).
 * 3. Upserts the user into PostgreSQL `admin_users` with the `SUPER_ADMIN` role.
 *
 * Usage:
 *   npm.cmd run admin:bootstrap -- your-email@gmail.com
 *   npm.cmd run admin:bootstrap -- your-email@gmail.com "YourDisplayName"
 */
import { PrismaClient } from '@prisma/client';
import * as admin from 'firebase-admin';
import * as fs from 'fs';
import * as path from 'path';

function loadEnvFileIfPresent(envPath: string): void {
  if (!fs.existsSync(envPath)) return;
  const content = fs.readFileSync(envPath, 'utf-8');
  for (const rawLine of content.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const eqIndex = line.indexOf('=');
    if (eqIndex <= 0) continue;
    const key = line.slice(0, eqIndex).trim();
    if (!key) continue;
    let value = line.slice(eqIndex + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    const existing = process.env[key];
    if (existing !== undefined) {
      if (
        key === 'GOOGLE_APPLICATION_CREDENTIALS' &&
        !fs.existsSync(existing) &&
        fs.existsSync(value)
      ) {
        console.warn(
          `Warning: GOOGLE_APPLICATION_CREDENTIALS='${existing}' does not exist; falling back to '${value}' from .env.`,
        );
        process.env[key] = value;
      }
      continue;
    }
    process.env[key] = value;
  }
}

async function main() {
  loadEnvFileIfPresent(path.resolve(__dirname, '../.env'));

  const email = process.argv[2]?.trim();
  const displayNameArg = process.argv[3]?.trim();

  if (!email || !email.includes('@')) {
    console.error('Usage: npm.cmd run admin:bootstrap -- <firebase-user-email> [displayName]');
    process.exit(1);
  }

  const projectId = process.env.FIREBASE_PROJECT_ID || 'studenthelper-b6a8e';
  if (!admin.apps.length) {
    const inlineJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
    const credential = inlineJson
      ? admin.credential.cert(JSON.parse(inlineJson) as admin.ServiceAccount)
      : admin.credential.applicationDefault();

    admin.initializeApp({
      projectId,
      credential,
    });
  }

  let fbUser: admin.auth.UserRecord;
  try {
    fbUser = await admin.auth().getUserByEmail(email);
  } catch (err) {
    const code = (err as { code?: string })?.code;
    if (code === 'auth/user-not-found') {
      console.error(
        `User '${email}' not found in Firebase Auth project '${projectId}'.\n` +
          `First create the user in Firebase Console -> Authentication -> Users -> Add user (or sign in once via Google), then re-run this script.`,
      );
      process.exit(1);
    }
    throw err;
  }

  // 1. Grant server-verified Firebase custom claim for Firestore rules
  await admin.auth().setCustomUserClaims(fbUser.uid, {
    admin: true,
    role: 'SUPER_ADMIN',
  });

  // 2. Upsert into PostgreSQL admin_users with SUPER_ADMIN role
  const prisma = new PrismaClient();
  try {
    const superAdminRole = await prisma.adminRole.upsert({
      where: { name: 'SUPER_ADMIN' },
      update: {},
      create: {
        name: 'SUPER_ADMIN',
        permissions: { create: [{ permission: '*' }] },
      },
    });

    const saved = await prisma.adminUser.upsert({
      where: { firebaseUid: fbUser.uid },
      update: {
        email: fbUser.email ?? email,
        displayName: displayNameArg || fbUser.displayName || email.split('@')[0],
        roleId: superAdminRole.id,
        isActive: true,
      },
      create: {
        firebaseUid: fbUser.uid,
        email: fbUser.email ?? email,
        displayName: displayNameArg || fbUser.displayName || email.split('@')[0],
        roleId: superAdminRole.id,
        isActive: true,
      },
    });

    console.log(
      JSON.stringify(
        {
          status: 'SUPER_ADMIN_READY',
          firebaseUid: fbUser.uid,
          email: saved.email,
          displayName: saved.displayName,
          role: 'SUPER_ADMIN',
          firestoreClaim: { admin: true, role: 'SUPER_ADMIN' },
        },
        null,
        2,
      ),
    );
  } finally {
    await prisma.$disconnect();
  }
}

main().catch((err) => {
  console.error('Failed to bootstrap SUPER_ADMIN:', err instanceof Error ? err.message : err);
  process.exit(1);
});
