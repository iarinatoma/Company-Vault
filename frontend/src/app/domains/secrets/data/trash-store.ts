import { HttpErrorResponse } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom, Observable } from 'rxjs';
import { TrashedSecret } from '@app/secrets/models/trashed-secret';
import { TrashClient } from './trash-client';

type Status = 'idle' | 'loading' | 'saving';

/** State of the trash page of one vault: its deleted secrets, restore and delete for good. */
@Injectable()
export class TrashStore {
  private readonly client = inject(TrashClient);

  private vaultId = '';

  private readonly _items = signal<readonly TrashedSecret[]>([]);
  private readonly _status = signal<Status>('idle');
  private readonly _loadError = signal<string | null>(null);
  private readonly _saveError = signal<string | null>(null);

  readonly items = this._items.asReadonly();
  readonly loadError = this._loadError.asReadonly();
  readonly saveError = this._saveError.asReadonly();
  readonly loading = computed(() => this._status() === 'loading');
  readonly saving = computed(() => this._status() === 'saving');

  async load(vaultId: string): Promise<void> {
    this.vaultId = vaultId;
    this._status.set('loading');
    this._loadError.set(null);
    try {
      this._items.set(await firstValueFrom(this.client.list(vaultId)));
    } catch (error) {
      this._loadError.set(describe(error));
    } finally {
      this._status.set('idle');
    }
  }

  /** Puts a secret back into the vault; true on success. */
  restore(secretId: string): Promise<boolean> {
    return this.write(secretId, () => this.client.restore(this.vaultId, secretId));
  }

  /** Deletes a secret for good; true on success. */
  deleteForGood(secretId: string): Promise<boolean> {
    return this.write(secretId, () => this.client.deleteForGood(this.vaultId, secretId));
  }

  clearSaveError(): void {
    this._saveError.set(null);
  }

  /** Runs a change and, on success, takes the secret off the trash list. */
  private async write(secretId: string, request: () => Observable<void>): Promise<boolean> {
    this._status.set('saving');
    this._saveError.set(null);
    try {
      await firstValueFrom(request());
      this._items.update((items) => items.filter((item) => item.id !== secretId));
      return true;
    } catch (error) {
      this._saveError.set(describe(error));
      return false;
    } finally {
      this._status.set('idle');
    }
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'FORBIDDEN':
        return $localize`:@@trash.err.forbidden:Only vault managers can see and change the trash.`;
      case 'VAULT_ARCHIVED':
        return $localize`:@@trash.err.archived:This vault is archived: nothing can be restored or deleted.`;
      case 'SECRET_NOT_FOUND':
        return $localize`:@@trash.err.notFound:This secret is no longer in the trash.`;
      case 'VAULT_NOT_FOUND':
        return $localize`:@@trash.err.vaultNotFound:Vault not found.`;
    }
    if (error.status === 0) return $localize`:@@trash.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@trash.err.generic:Something went wrong. Please try again.`;
}
