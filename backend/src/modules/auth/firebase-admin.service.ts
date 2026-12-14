import { Injectable, Logger, OnModuleInit, UnauthorizedException } from '@nestjs/common';
import * as admin from 'firebase-admin';

export interface VerifiedFirebaseToken {
  uid: string;
  email?: string;
}

@Injectable()
export class FirebaseAdminService implements OnModuleInit {
  private readonly logger = new Logger(FirebaseAdminService.name);
  private app: admin.app.App | null = null;

  onModuleInit() {
    if (admin.apps.length > 0) {
      this.app = admin.apps[0] ?? null;
      return;
    }

    const projectId = process.env.FIREBASE_PROJECT_ID;
    try {
      this.app = admin.initializeApp({
        ...(projectId ? { projectId } : {}),
        credential: admin.credential.applicationDefault(),
      });
    } catch (err) {
      this.logger.warn(
        `Firebase Admin SDK initialized without default credentials (${err instanceof Error ? err.message : 'unavailable'}). Token verification will fail closed until credentials are configured.`,
      );
    }
  }

  async verifyIdToken(idToken: string): Promise<VerifiedFirebaseToken> {
    if (!idToken || !idToken.trim()) {
      throw new UnauthorizedException('Missing authentication token.');
    }
    if (!this.app) {
      throw new UnauthorizedException('Firebase Authentication is not configured on the server.');
    }
    try {
      const decoded = await this.app.auth().verifyIdToken(idToken, true);
      return {
        uid: decoded.uid,
        email: decoded.email,
      };
    } catch {
      throw new UnauthorizedException('Invalid or expired Firebase authentication token.');
    }
  }

  getMessaging(): admin.messaging.Messaging | null {
    return this.app ? this.app.messaging() : null;
  }

  getFirestore(): admin.firestore.Firestore | null {
    return this.app ? this.app.firestore() : null;
  }

  async verifyAppCheckToken(appCheckToken: string): Promise<{ appId: string }> {
    if (!appCheckToken || !appCheckToken.trim()) {
      throw new UnauthorizedException('Missing Firebase App Check token.');
    }
    if (!this.app) {
      throw new UnauthorizedException('Firebase App Check is not configured on the server.');
    }
    try {
      const verified = await this.app.appCheck().verifyToken(appCheckToken);
      return { appId: verified.appId };
    } catch {
      throw new UnauthorizedException('Invalid or expired Firebase App Check token.');
    }
  }
}
