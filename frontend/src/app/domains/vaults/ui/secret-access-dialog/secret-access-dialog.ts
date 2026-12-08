import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, output, signal } from '@angular/core';
import { firstValueFrom, Observable } from 'rxjs';
import { Secret } from '@app/secrets/models/secret';
import {
  BlockedOverrideEntry,
  GroupAccessEntry,
  ResourceAccessClient,
  ResourceAccessOverviewResponse,
  UserAccessEntry,
} from '@app/shared/auth/data/resource-access-client';

/**
 * "Who has access to this secret?" + immediate revocation & inheritance blocking:
 * shows every user and group with effective access, their source (secret, folder, vault, or group),
 * and lets managers revoke direct grants immediately or block inherited access with a NO_ACCESS override.
 */
@Component({
  selector: 'app-secret-access-dialog',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './secret-access-dialog.html',
})
export class SecretAccessDialog implements OnInit {
  readonly vaultId = input.required<string>();
  readonly secret = input.required<Secret>();
  readonly folderName = input<string | null>(null);
  readonly closed = output<void>();

  private readonly accessClient = inject(ResourceAccessClient);

  protected readonly overview = signal<ResourceAccessOverviewResponse | null>(null);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    try {
      await this.reload();
    } catch (error) {
      this.error.set(describe(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected revokeOrBlockUser(user: UserAccessEntry): Promise<boolean> {
    const blockInherited = !user.directOnResource;
    return this.run(() =>
      this.accessClient.revokeUserAccess('SECRET', this.secret().id, user.userId, blockInherited),
    );
  }

  protected revokeOrBlockGroup(group: GroupAccessEntry): Promise<boolean> {
    const blockInherited = !group.directOnResource;
    return this.run(() =>
      this.accessClient.revokeGroupAccess('SECRET', this.secret().id, group.groupId, blockInherited),
    );
  }

  protected restoreOverride(entry: BlockedOverrideEntry): Promise<boolean> {
    if (entry.principalType === 'USER') {
      return this.run(() => this.accessClient.revokeUserAccess('SECRET', this.secret().id, entry.principalId, false));
    }
    return this.run(() => this.accessClient.revokeGroupAccess('SECRET', this.secret().id, entry.principalId, false));
  }

  private async run(action: () => Observable<unknown>): Promise<boolean> {
    this.saving.set(true);
    this.error.set(null);
    try {
      await firstValueFrom(action());
      await this.reload();
      return true;
    } catch (error) {
      this.error.set(describe(error));
      return false;
    } finally {
      this.saving.set(false);
    }
  }

  private async reload(): Promise<void> {
    const data = await firstValueFrom(this.accessClient.overview('SECRET', this.secret().id));
    this.overview.set(data);
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'FORBIDDEN':
        return $localize`:@@secretAccess.err.forbidden:You need MANAGE on this secret to view or revoke access.`;
      case 'SECRET_NOT_FOUND':
        return $localize`:@@secretAccess.err.notFound:This secret does not exist any more.`;
      case 'VAULT_ARCHIVED':
        return $localize`:@@secretAccess.err.archived:This vault is archived and read-only.`;
      case 'LAST_MANAGER':
        return $localize`:@@secretAccess.err.lastManager:Cannot remove or block the last manager of this vault.`;
    }
    if (error.status === 0) return $localize`:@@secretAccess.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@secretAccess.err.generic:Something went wrong. Please try again.`;
}
