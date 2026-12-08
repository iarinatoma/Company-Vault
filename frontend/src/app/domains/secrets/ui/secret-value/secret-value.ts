import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { SecureClipboard } from '@app/secrets/data/secure-clipboard';
import { SecretsClient } from '@app/secrets/data/secrets-client';
import { RevealedSecret, SecretType } from '@app/secrets/models/secret';
import { secretValueLabel, webUrl } from '@app/secrets/util/secret-fields';

/**
 * The value of one secret in the list: masked until the user shows it, then the value together
 * with its type-specific fields (username and URL of a login, custom fields of any type), each
 * with a "Copy" button that empties the clipboard again shortly after.
 */
@Component({
  selector: 'app-secret-value',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './secret-value.html',
})
export class SecretValue {
  readonly type = input.required<SecretType>();
  readonly vaultId = input<string | null>(null);
  readonly secretId = input<string | null>(null);
  /** Null while masked; set only after an explicit "Show". */
  readonly revealed = input<RevealedSecret | null>(null);

  private readonly clipboard = inject(SecureClipboard);
  private readonly secrets = inject(SecretsClient);

  protected readonly isLogin = computed(() => this.type() === 'LOGIN');
  protected readonly valueLabel = computed(() => secretValueLabel(this.type()));

  protected link(url: string): string | null {
    return webUrl(url);
  }

  protected copy(text: string): void {
    void this.clipboard.copy(text);
    const vaultId = this.vaultId();
    const secretId = this.secretId();
    if (vaultId && secretId) {
      void this.secrets.copy(vaultId, secretId).subscribe();
    }
  }
}
