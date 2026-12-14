import { getApp, getApps, initializeApp, type FirebaseApp } from 'firebase/app';
import {
  getAuth,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signOut,
  type Auth,
  type User,
} from 'firebase/auth';
import { getFirestore, type Firestore } from 'firebase/firestore';
import { setStoredAdminToken } from './admin-api';

const firebaseConfig = {
  apiKey: process.env.NEXT_PUBLIC_FIREBASE_API_KEY ?? '',
  authDomain:
    process.env.NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN ?? 'studenthelper-b6a8e.firebaseapp.com',
  projectId: process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID ?? 'studenthelper-b6a8e',
  storageBucket:
    process.env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET ?? 'studenthelper-b6a8e.firebasestorage.app',
  messagingSenderId:
    process.env.NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID ?? '205233744839',
  appId: process.env.NEXT_PUBLIC_FIREBASE_APP_ID ?? '',
};

export interface FirebaseAdminIdentity {
  uid: string;
  email: string;
  displayName: string;
  role: string;
  isAdmin: boolean;
  idToken: string;
}

export function getFirebaseApp(): FirebaseApp {
  return getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);
}

export function getFirebaseAuth(): Auth {
  return getAuth(getFirebaseApp());
}

export function getFirebaseDb(): Firestore {
  return getFirestore(getFirebaseApp());
}

export async function resolveAdminIdentity(
  user: User,
  forceRefresh = false,
): Promise<FirebaseAdminIdentity> {
  const tokenResult = await user.getIdTokenResult(forceRefresh);
  const claims = tokenResult.claims;
  const isAdmin = claims.admin === true;
  const role = typeof claims.role === 'string' ? claims.role : isAdmin ? 'ADMIN' : 'USER';

  if (isAdmin) {
    setStoredAdminToken(tokenResult.token);
  } else {
    setStoredAdminToken('');
  }

  return {
    uid: user.uid,
    email: user.email ?? '',
    displayName: user.displayName || (user.email ? user.email.split('@')[0] : 'Admin'),
    role,
    isAdmin,
    idToken: tokenResult.token,
  };
}

export async function signInFirebaseAdmin(
  email: string,
  password: string,
): Promise<FirebaseAdminIdentity> {
  const auth = getFirebaseAuth();
  const credential = await signInWithEmailAndPassword(auth, email.trim(), password);
  const identity = await resolveAdminIdentity(credential.user, true);

  if (!identity.isAdmin) {
    await signOut(auth);
    setStoredAdminToken('');
    throw new Error(
      `Signed in as ${identity.email}, but this account does not have Firebase Admin claims. Run "npm.cmd run admin:bootstrap -- ${identity.email}" in backend/ first.`,
    );
  }

  return identity;
}

export async function signOutFirebaseAdmin(): Promise<void> {
  const auth = getFirebaseAuth();
  setStoredAdminToken('');
  await signOut(auth);
}

export function subscribeFirebaseAdminAuth(
  onUpdate: (identity: FirebaseAdminIdentity | null, error?: string) => void,
): () => void {
  const auth = getFirebaseAuth();
  return onAuthStateChanged(auth, (user) => {
    if (!user) {
      setStoredAdminToken('');
      onUpdate(null);
      return;
    }

    resolveAdminIdentity(user, false)
      .then((identity) => {
        if (!identity.isAdmin) {
          onUpdate(
            null,
            `Account ${identity.email} is missing Firebase Admin claims (admin: true).`,
          );
          return;
        }
        onUpdate(identity);
      })
      .catch((err: unknown) => {
        onUpdate(null, err instanceof Error ? err.message : 'Unable to verify Firebase session.');
      });
  });
}

export const FIREBASE_PROJECT_ID = firebaseConfig.projectId;
