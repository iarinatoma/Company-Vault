import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from '@app/shared/auth/data/auth-guard';
import { Role } from '@app/shared/auth/models/auth';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'home' },
  {
    path: 'login',
    canActivate: [guestGuard],
    loadChildren: () => import('@app/account/account.routes').then((m) => m.accountRoutes),
  },
  {
    path: 'register',
    canActivate: [guestGuard],
    loadComponent: () => import('@app/account/feature-register/register').then((m) => m.Register),
  },
  {
    path: 'forgot-password',
    canActivate: [guestGuard],
    loadComponent: () =>
      import('@app/account/feature-forgot-password/forgot-password').then((m) => m.ForgotPassword),
  },
  {
    path: 'reset-password',
    canActivate: [guestGuard],
    loadComponent: () =>
      import('@app/account/feature-reset-password/reset-password').then((m) => m.ResetPassword),
  },
  {
    // a one-time share link opens for anyone holding it, signed in or not
    path: 'share',
    loadComponent: () =>
      import('@app/share/feature-open-share-link/open-share-link').then((m) => m.OpenShareLink),
  },
  {
    path: 'home',
    canActivate: [authGuard],
    loadChildren: () => import('@app/home/home.routes').then((m) => m.homeRoutes),
  },
    {
    path: 'vaults',
    canActivate: [authGuard],
    loadChildren: () => import('@app/vaults/vaults.routes').then((m) => m.vaultsRoutes),
  },
  {
    path: 'groups',
    canActivate: [roleGuard],
    data: { roles: ['ADMINISTRATOR'] satisfies Role[] },
    loadChildren: () => import('@app/groups/groups.routes').then((m) => m.groupsRoutes),
  },
  {
    path: 'audit',
    canActivate: [roleGuard],
    data: { roles: ['AUDITOR', 'ADMINISTRATOR'] satisfies Role[] },
    loadChildren: () => import('@app/audit/audit.routes').then((m) => m.auditRoutes),
  },
  {
    path: 'admin',
    canActivate: [roleGuard],
    data: { roles: ['ADMINISTRATOR'] satisfies Role[] },
    loadChildren: () => import('@app/home/home.routes').then((m) => m.homeRoutes),
  },
  { path: '**', redirectTo: 'home' },
];
