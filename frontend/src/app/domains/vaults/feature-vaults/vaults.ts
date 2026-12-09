import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { UsersClient } from '@app/home/data/users-client';
import { AuthStore } from '@app/shared/auth/data/auth-store';
import { User } from '@app/shared/auth/models/auth';
import { ProjectRequestsClient } from '@app/vaults/data/project-requests-client';
import { VaultsStore } from '@app/vaults/data/vaults-store';
import { CreateProjectCreationRequestInput, ProjectCreationRequest } from '@app/vaults/models/project-request';
import { ProjectRequestDialog } from '@app/vaults/ui/project-request-dialog/project-request-dialog';
import { VaultForm, VaultFormValue } from '@app/vaults/ui/vault-form/vault-form';
import { VaultType } from '@app/vaults/models/vault';

/** The vaults the signed-in user may see; `?type=PROJECT` (the "Projects" menu) shows project vaults only. */
@Component({
  selector: 'app-vaults',
  imports: [DatePipe, RouterLink, RouterLinkActive, VaultForm, ProjectRequestDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './vaults.html',
})
export class Vaults implements OnInit {
  /** Query parameter `type` (component input binding). */
  readonly type = input<string | undefined>();

  private readonly usersClient = inject(UsersClient);
  private readonly projectRequestsClient = inject(ProjectRequestsClient);

  protected readonly user = inject(AuthStore).user;
  protected readonly store = inject(VaultsStore);

  protected readonly isAdmin = computed(() => this.user()?.role === 'ADMINISTRATOR');
  protected readonly isProjectOwner = computed(() => this.user()?.role === 'PROJECT_OWNER');
  protected readonly tabs: readonly { label: string; type: VaultType | null }[] = [
    { label: $localize`:@@vaults.tabAll:All`, type: null },
    { label: $localize`:@@vaults.tabGeneral:General`, type: 'GENERAL' },
    { label: $localize`:@@vaults.tabProject:Projects`, type: 'PROJECT' },
    { label: $localize`:@@vaults.tabPersonal:Personal`, type: 'PERSONAL' },
  ];
  protected readonly search = signal('');
  protected readonly visibleVaults = computed(() => {
    const type = this.type();
    const term = this.search().trim().toLowerCase();
    return this.store
      .items()
      .filter((vault) => !type || vault.type === type)
      .filter((vault) => term === '' || vault.name.toLowerCase().includes(term));
  });

  protected readonly creating = signal<'GENERAL' | 'PROJECT' | null>(null);
  protected readonly owners = signal<readonly User[]>([]);

  protected readonly requestingProject = signal(false);
  protected readonly requestSaving = signal(false);
  protected readonly requestError = signal<string | null>(null);
  protected readonly myProjectRequests = signal<readonly ProjectCreationRequest[]>([]);
  protected readonly pendingProjectRequests = signal<readonly ProjectCreationRequest[]>([]);

  protected onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  ngOnInit(): void {
    void this.store.load();
    void this.loadProjectRequests();
  }

  protected async loadProjectRequests(): Promise<void> {
    try {
      if (this.isAdmin()) {
        this.pendingProjectRequests.set(await firstValueFrom(this.projectRequestsClient.pending()));
      } else if (this.isProjectOwner()) {
        this.myProjectRequests.set(await firstValueFrom(this.projectRequestsClient.mine()));
      }
    } catch {
      // Ignore if endpoint is temporarily unavailable
    }
  }

  protected openRequestProject(): void {
    this.requestError.set(null);
    this.requestingProject.set(true);
  }

  protected async submitProjectRequest(input: CreateProjectCreationRequestInput): Promise<void> {
    this.requestSaving.set(true);
    this.requestError.set(null);
    try {
      await firstValueFrom(this.projectRequestsClient.submit(input));
      this.requestingProject.set(false);
      await this.loadProjectRequests();
    } catch (error) {
      this.requestError.set(describeRequestError(error));
    } finally {
      this.requestSaving.set(false);
    }
  }

  protected async withdrawProjectRequest(requestId: string): Promise<void> {
    this.requestSaving.set(true);
    this.requestError.set(null);
    try {
      await firstValueFrom(this.projectRequestsClient.withdraw(requestId));
      await this.loadProjectRequests();
    } catch (error) {
      this.requestError.set(describeRequestError(error));
    } finally {
      this.requestSaving.set(false);
    }
  }

  protected async approveProjectRequest(requestId: string): Promise<void> {
    this.requestSaving.set(true);
    this.requestError.set(null);
    try {
      await firstValueFrom(this.projectRequestsClient.approve(requestId));
      await Promise.all([this.loadProjectRequests(), this.store.load()]);
    } catch (error) {
      this.requestError.set(describeRequestError(error));
    } finally {
      this.requestSaving.set(false);
    }
  }

  protected async denyProjectRequest(requestId: string): Promise<void> {
    this.requestSaving.set(true);
    this.requestError.set(null);
    try {
      await firstValueFrom(this.projectRequestsClient.deny(requestId));
      await this.loadProjectRequests();
    } catch (error) {
      this.requestError.set(describeRequestError(error));
    } finally {
      this.requestSaving.set(false);
    }
  }

  protected async openCreate(kind: 'GENERAL' | 'PROJECT'): Promise<void> {
    this.store.clearSaveError();
    this.creating.set(kind);
    if (!this.isAdmin()) return;
    try {
      const page = await firstValueFrom(this.usersClient.list(0, 100));
      this.owners.set(page.content);
    } catch {
      this.owners.set([]);
    }
  }

  protected async create(value: VaultFormValue): Promise<void> {
    const kind = this.creating();
    if (kind === null) return;
    const ok =
      kind === 'PROJECT'
        ? await this.store.createProject(value)
        : await this.store.create({ ...value, ownerId: value.ownerId ?? '' });
    if (ok) this.creating.set(null);
  }
}

function describeRequestError(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    const code = (error.error as { code?: string } | null)?.code;
    switch (code) {
      case 'PROJECT_REQUEST_ALREADY_PENDING':
        return $localize`:@@projectRequest.err.duplicate:You already have an open request for this project name.`;
      case 'VALIDATION_FAILED':
        return $localize`:@@projectRequest.err.validation:Please check your input.`;
      case 'FORBIDDEN':
        return $localize`:@@projectRequest.err.forbidden:You are not allowed to perform this action.`;
    }
    if (error.status === 0) return $localize`:@@projectRequest.err.unreachable:The server is not reachable.`;
  }
  return $localize`:@@projectRequest.err.generic:Something went wrong. Please try again.`;
}
