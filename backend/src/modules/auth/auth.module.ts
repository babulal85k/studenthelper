import { Global, Module } from '@nestjs/common';
import { AdminRbacGuard, FirebaseAuthGuard } from './auth.guards';
import { FirebaseAdminService } from './firebase-admin.service';

@Global()
@Module({
  providers: [FirebaseAdminService, FirebaseAuthGuard, AdminRbacGuard],
  exports: [FirebaseAdminService, FirebaseAuthGuard, AdminRbacGuard],
})
export class AuthModule {}
