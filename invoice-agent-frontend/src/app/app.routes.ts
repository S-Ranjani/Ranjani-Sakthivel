import { Routes } from '@angular/router';
import { roleGuard } from './core/auth/auth.guard';
import { LoginComponent } from './features/login/login.component';
import { UploadComponent } from './features/upload/upload.component';
import { ReviewQueueComponent } from './features/review/review-queue.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent },
  { path: 'upload', component: UploadComponent, canActivate: [roleGuard(['UPLOADER', 'APPROVER'])] },
  { path: 'review', component: ReviewQueueComponent, canActivate: [roleGuard(['APPROVER'])] },
  { path: '', redirectTo: 'login', pathMatch: 'full' },
  { path: '**', redirectTo: 'login' }
];
