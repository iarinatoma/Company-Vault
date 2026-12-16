import { HttpErrorResponse } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { VaultType } from '@app/vaults/models/vault';
import { VaultOverview } from '@app/vaults/models/vault-overview';
import { VaultOverviewClient } from './vault-overview-client';

/**
 * State of the administrators' overview page: every vault with its owners and counts, the totals
 * and the filters (name or owner, type, archived ones shown or not). Metadata only.
 */
@Injectable()
export class VaultOverviewStore {
  private readonly client = inject(VaultOverviewClient);

  private readonly _items = signal<readonly VaultOverview[]>([]);
  private readonly _loading = signal(false);
  private readonly _loadError = signal<string | null>(null);
  private readonly _search = signal('');
  private readonly _type = signal<VaultType | null>(null);
  private readonly _showArchived = signal(true);

  readonly items = this._items.asReadonly();
  readonly loading = this._loading.asReadonly();
  readonly loadError = this._loadError.asReadonly();
  readonly search = this._search.asReadonly();
  readonly type = this._type.asReadonly();
  readonly showArchived = this._showArchived.asReadonly();

  /** Totals over all vaults, whatever the filters. */
  readonly vaultCount = computed(() => this._items().length);
  readonly archivedCount = computed(() => this._items().filter((vault) => vault.archived).length);
  readonly secretCount = computed(() =>
    this._items().reduce((sum, vault) => sum + vault.secretCount, 0),
  );

  /** The rows that match the filters; the search looks at the name and the owners' e-mails. */
  readonly visible = computed(() => {
    const term = this._search().trim().toLowerCase();
    const type = this._type();
    const showArchived = this._showArchived();
    return this._items().filter((vault) => {
      if (!showArchived && vault.archived) return false;
      if (type !== null && vault.type !== type) return false;
      if (term === '') return true;
      return (
        vault.name.toLowerCase().includes(term) ||
        vault.ownerEmails.some((email) => email.toLowerCase().includes(term))
      );
    });
  });

  async load(): Promise<void> {
    this._loading.set(true);
    this._loadError.set(null);
    try {
      this._items.set(await firstValueFrom(this.client.overview()));
    } catch (error) {
      this._loadError.set(describe(error));
    } finally {
      this._loading.set(false);
    }
  }

  setSearch(term: string): void {
    this._search.set(term);
  }

  setType(type: VaultType | null): void {
    this._type.set(type);
  }

  setShowArchived(show: boolean): void {
    this._showArchived.set(show);
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    if (code === 'FORBIDDEN' || error.status === 403) {
      return $localize`:@@overview.err.forbidden:Only administrators can see this overview.`;
    }
    if (error.status === 0) return $localize`:@@overview.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@overview.err.generic:Something went wrong. Please try again.`;
}
