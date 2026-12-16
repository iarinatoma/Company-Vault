import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit } from '@angular/core';
import { RouterLink } from '@angular/router';
import { VaultOverviewStore } from '@app/vaults/data/vault-overview-store';
import { VaultType } from '@app/vaults/models/vault';

/**
 * Administrators' overview of all vaults and projects (spec 4.7): owners and the number of
 * members, groups and live secrets of every vault, archived ones included. Metadata only — the
 * page gives the administrator no access to any secret.
 */
@Component({
  selector: 'app-admin-vault-overview',
  imports: [DatePipe, RouterLink],
  providers: [VaultOverviewStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './vault-overview.html',
})
export class AdminVaultOverview implements OnInit {
  protected readonly store = inject(VaultOverviewStore);

  ngOnInit(): void {
    void this.store.load();
  }

  protected onSearch(event: Event): void {
    this.store.setSearch((event.target as HTMLInputElement).value);
  }

  protected onType(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.store.setType(value === '' ? null : (value as VaultType));
  }

  protected onShowArchived(event: Event): void {
    this.store.setShowArchived((event.target as HTMLInputElement).checked);
  }

  protected typeLabel(type: VaultType): string {
    switch (type) {
      case 'PROJECT':
        return $localize`:@@overview.type.project:Project`;
      case 'PERSONAL':
        return $localize`:@@overview.type.personal:Personal`;
      default:
        return $localize`:@@overview.type.general:General`;
    }
  }
}
