import { HttpErrorResponse } from '@angular/common/http';
import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RevealedSecret } from '@app/secrets/models/secret';
import { SecretVersion } from '@app/secrets/models/secret-version';
import { SecretVersionsClient } from './secret-versions-client';
import { REVEAL_TIMEOUT_MS } from './secrets-store';

type Status = 'idle' | 'loading' | 'saving';

/**
 * State of the history dialog of one secret: its earlier versions, the ones shown right now and
 * restoring one. Provided by the dialog, so shown values are gone as soon as it closes; like in the
 * secret list, a shown value is also masked again after `REVEAL_TIMEOUT_MS`.
 */
@Injectable()
export class SecretHistoryStore {
  private readonly client = inject(SecretVersionsClient);
  private readonly revealTimeoutMs = inject(REVEAL_TIMEOUT_MS);
  private readonly hideTimers = new Map<string, ReturnType<typeof setTimeout>>();

  private vaultId = '';
  private secretId = '';

  private readonly _versions = signal<readonly SecretVersion[]>([]);
  private readonly _revealed = signal<ReadonlyMap<string, RevealedSecret>>(new Map());
  private readonly _status = signal<Status>('idle');
  private readonly _error = signal<string | null>(null);

  readonly versions = this._versions.asReadonly();
  /** Shown values by version id. */
  readonly revealed = this._revealed.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._status() === 'loading');
  readonly saving = computed(() => this._status() === 'saving');

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stopHideTimers());
  }

  async load(vaultId: string, secretId: string): Promise<void> {
    this.vaultId = vaultId;
    this.secretId = secretId;
    this._status.set('loading');
    this._error.set(null);
    try {
      this._versions.set(await firstValueFrom(this.client.list(vaultId, secretId)));
    } catch (error) {
      this._error.set(describe(error));
    } finally {
      this._status.set('idle');
    }
  }

  async reveal(versionId: string): Promise<void> {
    this._error.set(null);
    try {
      const revealed = await firstValueFrom(
        this.client.reveal(this.vaultId, this.secretId, versionId),
      );
      this._revealed.update((values) => new Map(values).set(versionId, revealed));
      this.startHideTimer(versionId);
    } catch (error) {
      this._error.set(describe(error));
    }
  }

  hide(versionId: string): void {
    const timer = this.hideTimers.get(versionId);
    if (timer !== undefined) {
      clearTimeout(timer);
      this.hideTimers.delete(versionId);
    }
    this._revealed.update((values) => {
      const next = new Map(values);
      next.delete(versionId);
      return next;
    });
  }

  /** Copies a version back into the secret; true on success. */
  async restore(versionId: string): Promise<boolean> {
    this._status.set('saving');
    this._error.set(null);
    try {
      await firstValueFrom(this.client.restore(this.vaultId, this.secretId, versionId));
      return true;
    } catch (error) {
      this._error.set(describe(error));
      return false;
    } finally {
      this._status.set('idle');
    }
  }

  clearError(): void {
    this._error.set(null);
  }

  private startHideTimer(versionId: string): void {
    const previous = this.hideTimers.get(versionId);
    if (previous !== undefined) clearTimeout(previous);
    this.hideTimers.set(versionId, setTimeout(() => this.hide(versionId), this.revealTimeoutMs));
  }

  private stopHideTimers(): void {
    for (const timer of this.hideTimers.values()) clearTimeout(timer);
    this.hideTimers.clear();
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'FORBIDDEN':
        return $localize`:@@history.err.forbidden:You do not have the required access to this secret.`;
      case 'VAULT_ARCHIVED':
        return $localize`:@@history.err.archived:This vault is archived: versions can be viewed but not restored.`;
      case 'SECRET_NOT_FOUND':
        return $localize`:@@history.err.notFound:This secret no longer exists.`;
      case 'SECRET_VERSION_NOT_FOUND':
        return $localize`:@@history.err.versionNotFound:This version no longer exists.`;
    }
    if (error.status === 0) return $localize`:@@history.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@history.err.generic:Something went wrong. Please try again.`;
}
