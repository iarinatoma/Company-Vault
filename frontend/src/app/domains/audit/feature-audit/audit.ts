import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { AuditAction, AuditEvent } from '@app/audit/models/audit-event';
import { AuditClient, AuditFilters, PageInfo } from '@app/audit/data/audit-client';

@Component({
  selector: 'app-audit',
  imports: [FormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './audit.html',
})
export class Audit {
  private readonly client = inject(AuditClient);

  readonly items = signal<readonly AuditEvent[]>([]);
  readonly loading = signal(false);
  readonly exporting = signal(false);
  readonly error = signal<string | null>(null);
  readonly page = signal<PageInfo>({
    size: 20,
    number: 0,
    totalElements: 0,
    totalPages: 0,
  });

  actorEmail = '';
  projectId = '';
  action: AuditAction | '' = '';
  from = '';
  to = '';

  readonly actions: readonly AuditAction[] = [
    'LOGIN', 'LOGIN_FAILED', 'LOGOUT',
    'SECRET_VIEWED', 'SECRET_COPIED', 'SECRET_CREATED', 'SECRET_UPDATED',
    'SECRET_MOVED', 'SECRET_DELETED', 'SHARED', 'SHARE_LINK_REVOKED',
    'SHARE_LINK_REDEEMED', 'PERMISSION_CHANGED',
    'VAULT_CREATED', 'VAULT_UPDATED', 'VAULT_ARCHIVED', 'VAULT_DELETED',
    'USER_CREATED', 'USER_UPDATED', 'USER_DELETED', 'EXPORT', 'ADMIN_ACTION',
    'TWO_FACTOR_CHALLENGE', 'TWO_FACTOR_FAILED',
    'ACCESS_REQUEST_APPROVED', 'ACCESS_REQUEST_DENIED', 'ACCESS_REQUEST_WITHDRAWN',
    'GROUP_CREATED', 'GROUP_UPDATED', 'GROUP_DELETED',
  ];

  readonly hasPrevious = computed(() => this.page().number > 0);
  readonly hasNext = computed(() => this.page().number < this.page().totalPages - 1);

  constructor() {
    void this.load();
  }

  async load(pageIndex: number = this.page().number): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      const result = await firstValueFrom(this.client.list(pageIndex, 20, this.filters()));
      this.items.set(result.content);
      this.page.set(result.page);
    } catch {
      this.error.set('Audit logs could not be loaded.');
    } finally {
      this.loading.set(false);
    }
  }

  async applyFilters(): Promise<void> {
    await this.load(0);
  }

  async clearFilters(): Promise<void> {
    this.actorEmail = '';
    this.projectId = '';
    this.action = '';
    this.from = '';
    this.to = '';
    await this.load(0);
  }

  async exportCsv(): Promise<void> {
    this.exporting.set(true);
    this.error.set(null);
    try {
      const blob = await firstValueFrom(this.client.exportCsv(this.filters()));
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      const today = new Date().toISOString().slice(0, 10);
      link.href = url;
      link.download = `audit-events-${today}.csv`;
      link.click();
      URL.revokeObjectURL(url);
    } catch {
      this.error.set('Audit logs could not be exported.');
    } finally {
      this.exporting.set(false);
    }
  }

  previous(): Promise<void> {
    return this.hasPrevious() ? this.load(this.page().number - 1) : Promise.resolve();
  }

  next(): Promise<void> {
    return this.hasNext() ? this.load(this.page().number + 1) : Promise.resolve();
  }

  private filters(): AuditFilters {
    return {
      actorEmail: this.actorEmail.trim() || undefined,
      projectId: this.projectId.trim() || undefined,
      action: this.action || undefined,
      from: this.from || undefined,
      to: this.to || undefined,
    };
  }
}
