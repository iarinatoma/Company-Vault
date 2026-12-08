import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  OnInit,
  output,
  signal,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FoldersClient } from '@app/secrets/data/folders-client';
import { Folder } from '@app/secrets/models/secret';
import { ACCESS_LEVELS, AccessLevel } from '@app/shared/auth/models/access';
import { AccessRequestsClient } from '@app/vaults/data/access-requests-client';
import { AccessRequest } from '@app/vaults/models/access-request';
import { Vault } from '@app/vaults/models/vault';
import { todayAsDateInput, untilEndOfDay } from '@app/vaults/util/expiry';

/** What one can ask for: more on the vault itself, or a level on one of its folders. */
interface Target {
  readonly value: string;
  readonly label: string;
  readonly current: AccessLevel;
}

const VAULT_TARGET = 'VAULT';

/**
 * Access requests on the vault page (spec 4.4, optional). Someone who is in the vault asks for more
 * on it or on one of its folders — for a while if they want (a temporary upgrade falls back
 * afterwards) — and sees what became of their requests. Whoever manages the vault or a folder sees
 * the open requests they may decide, with Approve / Deny. Nobody asks for vaults they are not in.
 */
@Component({
  selector: 'app-access-requests-panel',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './access-requests-panel.html',
})
export class AccessRequestsPanel implements OnInit {
  readonly vault = input.required<Vault>();
  readonly isAdmin = input(false);
  /** A request was approved or denied: the member lists on the page may have changed. */
  readonly decided = output<void>();

  private readonly client = inject(AccessRequestsClient);
  private readonly foldersClient = inject(FoldersClient);

  protected readonly inbox = signal<readonly AccessRequest[]>([]);
  protected readonly mine = signal<readonly AccessRequest[]>([]);
  private readonly folders = signal<readonly Folder[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly formOpen = signal(false);
  protected readonly target = signal(VAULT_TARGET);
  protected readonly level = signal<AccessLevel | ''>('');
  protected readonly until = signal('');
  protected readonly reason = signal('');
  protected readonly today = todayAsDateInput();

  /** One can ask inside a vault one is in — not in a personal or an archived one. */
  protected readonly canAsk = computed(() => {
    const vault = this.vault();
    return vault.canEnter && vault.type !== 'PERSONAL' && !vault.archived;
  });

  /** The vault and the visible folders on which one could still get more. */
  protected readonly targets = computed<readonly Target[]>(() => {
    const vault = this.vault();
    const targets: Target[] = [];
    if (vault.accessLevel !== 'MANAGE') {
      targets.push({ value: VAULT_TARGET, label: vault.name, current: vault.accessLevel });
    }
    for (const folder of this.folders()) {
      if (folder.accessLevel !== 'MANAGE') {
        targets.push({ value: folder.id, label: `📁 ${folder.name}`, current: folder.accessLevel });
      }
    }
    return targets;
  });

  /** The levels above what one has on the chosen target. */
  protected readonly levels = computed<readonly AccessLevel[]>(() => {
    const current = this.targets().find((target) => target.value === this.target())?.current ?? 'NO_ACCESS';
    return ACCESS_LEVELS.filter((level) => ACCESS_LEVELS.indexOf(level) > ACCESS_LEVELS.indexOf(current));
  });

  async ngOnInit(): Promise<void> {
    const vault = this.vault();
    try {
      const [inbox, mine, folders] = await Promise.all([
        vault.canEnter || this.isAdmin() ? firstValueFrom(this.client.pending(vault.id)) : Promise.resolve([]),
        firstValueFrom(this.client.mine()),
        vault.canEnter ? firstValueFrom(this.foldersClient.list(vault.id)) : Promise.resolve([]),
      ]);
      this.inbox.set(inbox);
      this.mine.set(mine.filter((request) => request.vaultId === vault.id));
      this.folders.set(folders);
    } catch (error) {
      this.error.set(describe(error));
    }
  }

  protected openForm(): void {
    const first = this.targets()[0];
    this.target.set(first?.value ?? VAULT_TARGET);
    this.level.set(this.levels()[0] ?? '');
    this.until.set('');
    this.reason.set('');
    this.error.set(null);
    this.formOpen.set(true);
  }

  protected chooseTarget(value: string): void {
    this.target.set(value);
    this.level.set(this.levels()[0] ?? '');
  }

  protected async submit(): Promise<void> {
    const level = this.level();
    if (level === '') return;
    const target = this.target();
    const reason = this.reason().trim();
    const ok = await this.run(async () => {
      await firstValueFrom(
        this.client.create({
          resourceType: target === VAULT_TARGET ? 'VAULT' : 'FOLDER',
          resourceId: target === VAULT_TARGET ? this.vault().id : target,
          accessLevel: level,
          reason: reason === '' ? null : reason,
          until: untilEndOfDay(this.until()),
        }),
      );
      await this.reloadMine();
    });
    if (ok) this.formOpen.set(false);
  }

  protected withdraw(request: AccessRequest): Promise<boolean> {
    return this.run(async () => {
      await firstValueFrom(this.client.withdraw(request.id));
      await this.reloadMine();
    });
  }

  protected approve(request: AccessRequest): Promise<boolean> {
    return this.decide(() => firstValueFrom(this.client.approve(request.id)));
  }

  protected deny(request: AccessRequest): Promise<boolean> {
    return this.decide(() => firstValueFrom(this.client.deny(request.id)));
  }

  private async decide(action: () => Promise<unknown>): Promise<boolean> {
    const ok = await this.run(async () => {
      await action();
      this.inbox.set(await firstValueFrom(this.client.pending(this.vault().id)));
    });
    if (ok) this.decided.emit();
    return ok;
  }

  private async reloadMine(): Promise<void> {
    const mine = await firstValueFrom(this.client.mine());
    this.mine.set(mine.filter((request) => request.vaultId === this.vault().id));
  }

  private async run(action: () => Promise<void>): Promise<boolean> {
    this.saving.set(true);
    this.error.set(null);
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(describe(error));
      return false;
    } finally {
      this.saving.set(false);
    }
  }
}

function describe(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'ACCESS_REQUEST_ALREADY_PENDING':
        return $localize`:@@accessRequests.err.pending:You already asked for this; the request is still open.`;
      case 'ACCESS_ALREADY_GRANTED':
        return $localize`:@@accessRequests.err.granted:You already have this access.`;
      case 'ACCESS_REQUEST_NOT_FOUND':
        return $localize`:@@accessRequests.err.notFound:This request does not exist any more.`;
      case 'VAULT_ARCHIVED':
        return $localize`:@@accessRequests.err.archived:This vault is archived and read-only.`;
      case 'VALIDATION_FAILED':
        return $localize`:@@accessRequests.err.validation:This is not possible: please check the request.`;
      case 'FORBIDDEN':
        return $localize`:@@accessRequests.err.forbidden:You are not allowed to do this.`;
    }
    if (error.status === 0) return $localize`:@@accessRequests.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@accessRequests.err.generic:Something went wrong. Please try again.`;
}
