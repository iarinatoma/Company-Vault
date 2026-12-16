import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  OnInit,
  output,
  signal,
} from '@angular/core';
import { SecretHistoryStore } from '@app/secrets/data/secret-history-store';
import { Secret, SecretType } from '@app/secrets/models/secret';
import { SecretVersion } from '@app/secrets/models/secret-version';
import { SecretValue } from '@app/secrets/ui/secret-value/secret-value';
import { secretTypeLabel, toSecretType } from '@app/secrets/util/secret-fields';

/**
 * The version history of one secret: every edit kept the content before it. Everyone who can see
 * the secret can open an old version ("Show", masked again after a while); with WRITE (and not in
 * an archived vault) a version can be restored — the current content then becomes the newest
 * version, so a restore can be undone too.
 */
@Component({
  selector: 'app-secret-history-dialog',
  imports: [DatePipe, SecretValue],
  providers: [SecretHistoryStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './secret-history-dialog.html',
})
export class SecretHistoryDialog implements OnInit {
  readonly vaultId = input.required<string>();
  readonly secret = input.required<Secret>();
  /** WRITE on the secret and the vault not archived. */
  readonly canRestore = input(false);
  readonly restored = output<void>();
  readonly closed = output<void>();

  protected readonly store = inject(SecretHistoryStore);

  /** The version whose "Restore?" question is open. */
  protected readonly confirming = signal<string | null>(null);

  ngOnInit(): void {
    void this.store.load(this.vaultId(), this.secret().id);
  }

  protected toggle(version: SecretVersion): void {
    if (this.store.revealed().has(version.id)) this.store.hide(version.id);
    else void this.store.reveal(version.id);
  }

  protected askRestore(version: SecretVersion): void {
    this.store.clearError();
    this.confirming.set(version.id);
  }

  protected async confirmRestore(version: SecretVersion): Promise<void> {
    if (await this.store.restore(version.id)) {
      this.confirming.set(null);
      this.restored.emit();
    }
  }

  protected typeLabel(version: SecretVersion): string {
    return secretTypeLabel(toSecretType(version.type));
  }

  protected typeOf(version: SecretVersion): SecretType {
    return toSecretType(version.type);
  }
}
