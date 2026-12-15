import { Routes } from '@angular/router';
import { Trash } from '@app/secrets/feature-trash/trash';
import { VaultDetail } from '@app/vaults/feature-vault-detail/vault-detail';
import { Vaults } from '@app/vaults/feature-vaults/vaults';

export const vaultsRoutes: Routes = [
  { path: '', component: Vaults },
  { path: ':vaultId/trash', component: Trash },
  { path: ':vaultId', component: VaultDetail },
];
