import { DOCUMENT } from '@angular/common';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ShareLink, ShareLinkInput } from '@app/share/models/share-link';
import { describeShareError, shareLinkUrl } from '@app/share/util/share-link';
import { ShareLinksClient } from './share-links-client';

type Status = 'idle' | 'loading' | 'saving';

/**
 * State of the share dialog of one secret: its links and the address of a link that was just
 * created. That address exists only here, in memory, and is gone once the dialog closes — the
 * server keeps only a hash of the token and cannot show it again.
 */
@Injectable()
export class ShareLinksStore {
  private readonly client = inject(ShareLinksClient);
  private readonly document = inject(DOCUMENT);

  private vaultId = '';
  private secretId = '';
  private createdId: string | null = null;

  private readonly _links = signal<readonly ShareLink[]>([]);
  private readonly _createdUrl = signal<string | null>(null);
  private readonly _status = signal<Status>('idle');
  private readonly _error = signal<string | null>(null);

  readonly links = this._links.asReadonly();
  readonly createdUrl = this._createdUrl.asReadonly();
  readonly error = this._error.asReadonly();
  readonly loading = computed(() => this._status() === 'loading');
  readonly saving = computed(() => this._status() === 'saving');

  async load(vaultId: string, secretId: string): Promise<void> {
    this.vaultId = vaultId;
    this.secretId = secretId;
    this.forgetCreated();
    this._status.set('loading');
    this._error.set(null);
    try {
      this._links.set(await firstValueFrom(this.client.list(vaultId, secretId)));
    } catch (error) {
      this._error.set(describeShareError(error));
    } finally {
      this._status.set('idle');
    }
  }

  /** Creates a link and keeps its address so it can be copied; true on success. */
  async create(input: ShareLinkInput): Promise<boolean> {
    this._status.set('saving');
    this._error.set(null);
    try {
      const created = await firstValueFrom(this.client.create(this.vaultId, this.secretId, input));
      this.createdId = created.id;
      this._createdUrl.set(shareLinkUrl(this.document.location.origin, created.token));
    } catch (error) {
      this._error.set(describeShareError(error));
      return false;
    } finally {
      this._status.set('idle');
    }
    await this.reloadLinks();
    return true;
  }

  /** Revokes a link at once; true on success. */
  async revoke(linkId: string): Promise<boolean> {
    this._status.set('saving');
    this._error.set(null);
    try {
      await firstValueFrom(this.client.revoke(this.vaultId, this.secretId, linkId));
    } catch (error) {
      this._error.set(describeShareError(error));
      return false;
    } finally {
      this._status.set('idle');
    }
    if (linkId === this.createdId) this.forgetCreated();
    await this.reloadLinks();
    return true;
  }

  /** Forgets the address of the new link, e.g. to create another one. */
  forgetCreated(): void {
    this.createdId = null;
    this._createdUrl.set(null);
  }

  private async reloadLinks(): Promise<void> {
    try {
      this._links.set(await firstValueFrom(this.client.list(this.vaultId, this.secretId)));
    } catch (error) {
      this._error.set(describeShareError(error));
    }
  }
}
