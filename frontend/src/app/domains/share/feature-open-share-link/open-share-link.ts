import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { SecureClipboard } from '@app/secrets/data/secure-clipboard';
import { SecretType } from '@app/secrets/models/secret';
import { SecretValue } from '@app/secrets/ui/secret-value/secret-value';
import { secretTypeLabel } from '@app/secrets/util/secret-fields';
import { SharedSecretStore } from '@app/share/data/shared-secret-store';
import { tokenFromFragment } from '@app/share/util/share-link';

/**
 * Public page behind a one-time link (`/share#<token>`), for anyone holding the link — signed in
 * or not. The token is read from the URL fragment; the secret is fetched only when the person
 * clicks "Show secret", because every opening uses up one of the link's views.
 */
@Component({
  selector: 'app-open-share-link',
  imports: [DatePipe, SecretValue],
  providers: [SharedSecretStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './open-share-link.html',
})
export class OpenShareLink {
  protected readonly store = inject(SharedSecretStore);
  protected readonly clipboard = inject(SecureClipboard);

  constructor() {
    this.store.init(tokenFromFragment(inject(ActivatedRoute).snapshot.fragment));
  }

  protected open(): void {
    void this.store.open();
  }

  protected typeLabel(type: SecretType): string {
    return secretTypeLabel(type);
  }
}
