import { Routes } from '@angular/router';
import { Trash } from '@app/secrets/feature-trash/trash';
import { roleGuard } from '@app/shared/auth/data/auth-guard';
import { Role } from '@app/shared/auth/models/auth';
import { VaultDetail } from '@app/vaults/feature-vault-detail/vault-detail';
import { AdminVaultOverview } from '@app/vaults/feature-vault-overview/vault-overview';
import { Vaults } from '@app/vaults/feature-vaults/vaults';

export const vaultsRoutes: Routes = [
  { path: '', component: Vaults },
  {
    // the administrators' overview of all vaults (metadata only)
    path: 'overview',
    component: AdminVaultOverview,
    canActivate: [roleGuard],
    data: { roles: ['ADMINISTRATOR'] satisfies Role[] },
  },
  { path: ':vaultId/trash', component: Trash },
  { path: ':vaultId', component: VaultDetail },
];
