import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { CreateProjectCreationRequestInput, ProjectCreationRequest } from '@app/vaults/models/project-request';

@Injectable({ providedIn: 'root' })
export class ProjectRequestsClient {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(APP_CONFIG).baseUrl}/api/v1/project-requests`;

  submit(input: CreateProjectCreationRequestInput): Observable<ProjectCreationRequest> {
    return this.http.post<ProjectCreationRequest>(this.url, input);
  }

  mine(): Observable<ProjectCreationRequest[]> {
    return this.http.get<ProjectCreationRequest[]>(`${this.url}/mine`);
  }

  withdraw(requestId: string): Observable<ProjectCreationRequest> {
    return this.http.post<ProjectCreationRequest>(`${this.url}/${encodeURIComponent(requestId)}/withdraw`, {});
  }

  pending(): Observable<ProjectCreationRequest[]> {
    return this.http.get<ProjectCreationRequest[]>(`${this.url}/pending`);
  }

  approve(requestId: string): Observable<ProjectCreationRequest> {
    return this.http.post<ProjectCreationRequest>(`${this.url}/${encodeURIComponent(requestId)}/approve`, {});
  }

  deny(requestId: string): Observable<ProjectCreationRequest> {
    return this.http.post<ProjectCreationRequest>(`${this.url}/${encodeURIComponent(requestId)}/deny`, {});
  }
}
