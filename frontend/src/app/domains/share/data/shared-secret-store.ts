import { HttpErrorResponse } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RevealedSecret } from '@app/secrets/models/secret';
import { SharedSecret } from '@app/share/models/share-link';
import { describeShareError } from '@app/share/util/share-link';
import { ShareLinksClient } from './share-links-client';

/**
 * missing: the link has no token · ready: not opened yet · opening · opened ·
 * invalid: unknown, expired, used up or revoked · error: something else failed, try again.
 */
export type OpenState = 'missing' | 'ready' | 'opening' | 'opened' | 'invalid' | 'error';

/**
 * State of the public page that opens a one-time link. Nothing is sent — and no view is used —
 * until the person clicks "Show secret"; after that the token is never sent again from this page.
 */
@Injectable()
export class SharedSecretStore {
  private readonly client = inject(ShareLinksClient);

  private token: string | null = null;

  private readonly _state = signal<OpenState>('missing');
  private readonly _secret = signal<SharedSecret | null>(null);
  private readonly _error = signal<string | null>(null);

  readonly state = this._state.asReadonly();
  readonly secret = this._secret.asReadonly();
  readonly error = this._error.asReadonly();
  /** The value and fields in the shape the secret list shows them. */
  readonly revealed = computed<RevealedSecret | null>(() => {
    const secret = this._secret();
    return secret ? { value: secret.value, fields: secret.fields } : null;
  });

  /** Takes the token from the link; nothing is opened yet. */
  init(token: string | null): void {
    this.token = token;
    this._secret.set(null);
    this._error.set(null);
    this._state.set(token === null ? 'missing' : 'ready');
  }

  /** Opens the link: uses up one view and shows the secret. */
  async open(): Promise<void> {
    const token = this.token;
    if (token === null || this._state() === 'opening') return;
    this._state.set('opening');
    this._error.set(null);
    try {
      this._secret.set(await firstValueFrom(this.client.redeem(token)));
      this.token = null;
      this._state.set('opened');
    } catch (error) {
      // 404: unknown, expired, used up or revoked; 400: not even a well-formed token
      if (error instanceof HttpErrorResponse && (error.status === 404 || error.status === 400)) {
        this.token = null;
        this._state.set('invalid');
      } else {
        this._error.set(describeShareError(error));
        this._state.set('error');
      }
    }
  }
}
