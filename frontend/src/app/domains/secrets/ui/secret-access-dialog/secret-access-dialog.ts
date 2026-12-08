import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, output, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { SecretsClient } from '@app/secrets/data/secrets-client';
import { Secret, SecretAccess } from '@app/secrets/models/secret';

/**
 * "Who has access to this secret?" (spec 4.4): everyone who can see it, with their effective level
 * and where it comes from — the secret itself, its folder or the vault, their own grant or a group.
 * Read-only: access is changed on the vault (members) or the folder (its access dialog).
 */
@Component({
  selector: 'app-secret-access-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './secret-access-dialog.html',
})
export class SecretAccessDialog implements OnInit {
  readonly vaultId = input.required<string>();
  readonly secret = input.required<Secret>();
  /** Name of the secret's folder, shown for levels that come from it; null for a secret in the root. */
  readonly folderName = input<string | null>(null);
  readonly closed = output<void>();

  private readonly client = inject(SecretsClient);

  protected readonly rows = signal<readonly SecretAccess[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      this.rows.set(await firstValueFrom(this.client.access(this.vaultId(), this.secret().id)));
    } catch (error) {
      this.error.set(describe(error));
    } finally {
      this.loading.set(false);
    }
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'FORBIDDEN':
        return $localize`:@@secretAccess.err.forbidden:You need MANAGE on this secret to see who has access.`;
      case 'SECRET_NOT_FOUND':
        return $localize`:@@secretAccess.err.notFound:This secret does not exist any more.`;
    }
    if (error.status === 0) return $localize`:@@secretAccess.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@secretAccess.err.generic:Something went wrong. Please try again.`;
}