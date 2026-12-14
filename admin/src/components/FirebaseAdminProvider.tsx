'use client';

import { createContext, useContext, useEffect, useState } from 'react';
import {
  signInFirebaseAdmin,
  signOutFirebaseAdmin,
  subscribeFirebaseAdminAuth,
  type FirebaseAdminIdentity,
} from '@/lib/firebase-client';

interface FirebaseAdminContextValue {
  identity: FirebaseAdminIdentity | null;
  authLoading: boolean;
  authError: string | null;
  signIn: (email: string, password: string) => Promise<void>;
  signOut: () => Promise<void>;
}

const FirebaseAdminContext = createContext<FirebaseAdminContextValue | null>(null);

export function FirebaseAdminProvider({ children }: { children: React.ReactNode }) {
  const [identity, setIdentity] = useState<FirebaseAdminIdentity | null>(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [authError, setAuthError] = useState<string | null>(null);

  useEffect(() => {
    const unsubscribe = subscribeFirebaseAdminAuth((nextIdentity, err) => {
      setIdentity(nextIdentity);
      setAuthError(err ?? null);
      setAuthLoading(false);
    });
    return unsubscribe;
  }, []);

  async function signIn(email: string, password: string) {
    setAuthError(null);
    try {
      const next = await signInFirebaseAdmin(email, password);
      setIdentity(next);
    } catch (err: unknown) {
      const msg = formatFirebaseAuthError(err);
      setAuthError(msg);
      throw new Error(msg);
    }
  }

  async function signOut() {
    setAuthError(null);
    await signOutFirebaseAdmin();
    setIdentity(null);
  }

  return (
    <FirebaseAdminContext.Provider value={{ identity, authLoading, authError, signIn, signOut }}>
      {children}
    </FirebaseAdminContext.Provider>
  );
}

export function useFirebaseAdmin(): FirebaseAdminContextValue {
  const ctx = useContext(FirebaseAdminContext);
  if (!ctx) {
    throw new Error('useFirebaseAdmin must be used within FirebaseAdminProvider');
  }
  return ctx;
}

function formatFirebaseAuthError(err: unknown): string {
  const code = (err as { code?: string })?.code;
  switch (code) {
    case 'auth/invalid-credential':
    case 'auth/wrong-password':
    case 'auth/user-not-found':
      return 'Invalid email or password. Make sure you use the password set for this user in Firebase Console.';
    case 'auth/invalid-email':
      return 'Please enter a valid email address.';
    case 'auth/too-many-requests':
      return 'Too many failed sign-in attempts. Wait a minute and try again.';
    case 'auth/network-request-failed':
      return 'Network error while reaching Firebase Auth. Check your internet connection.';
    default:
      return err instanceof Error ? err.message : 'Sign-in failed.';
  }
}
