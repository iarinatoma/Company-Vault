import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { AuditAction, AuditEvent } from '@app/audit/models/audit-event';

export interface PageInfo {
  readonly size: number;
  readonly number: number;
  readonly totalElements: number;
  readonly totalPages: number;
}

export interface AuditEventPage {
  readonly content: readonly AuditEvent[];
  readonly page: PageInfo;
}

export interface AuditFilters {
  readonly actorId?: string;
  readonly actorEmail?: string;
  readonly projectId?: string;
  readonly action?: AuditAction;
  readonly from?: string;
  readonly to?: string;
}

@Injectable({ providedIn: 'root' })
export class AuditClient {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${inject(APP_CONFIG).baseUrl}/api/v1/audit-events`;

  list(page: number, size: number, filters: AuditFilters): Observable<AuditEventPage> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('sort', 'createdAt,desc');
    params = this.withFilters(params, filters);
    return this.http.get<AuditEventPage>(this.baseUrl, { params });
  }

  exportCsv(filters: AuditFilters): Observable<Blob> {
    let params = this.withFilters(new HttpParams(), filters);
    return this.http.get(`${this.baseUrl}/export`, {
      params,
      responseType: 'blob',
    });
  }

  private withFilters(params: HttpParams, filters: AuditFilters): HttpParams {
    if (filters.actorId) params = params.set('actorId', filters.actorId);
    if (filters.actorEmail) params = params.set('actorEmail', filters.actorEmail);
    if (filters.projectId) params = params.set('projectId', filters.projectId);
    if (filters.action) params = params.set('action', filters.action);
    if (filters.from) params = params.set('from', new Date(filters.from).toISOString());
    if (filters.to) params = params.set('to', new Date(`${filters.to}T23:59:59`).toISOString());
    return params;
  }
}
