import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { APP_CONFIG } from '@app/shared/config/util/app-config';
import { ResourceAccessClient } from './resource-access-client';

describe('ResourceAccessClient', () => {
  let client: ResourceAccessClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: APP_CONFIG, useValue: { baseUrl: 'http://localhost:8080' } },
      ],
    });
    client = TestBed.inject(ResourceAccessClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads the effective access overview for a resource', async () => {
    const pending = firstValueFrom(client.overview('SECRET', 'sec-1'));
    const req = http.expectOne('http://localhost:8080/api/v1/access/SECRET/sec-1');
    expect(req.request.method).toBe('GET');
    req.flush({ resourceType: 'SECRET', resourceId: 'sec-1', users: [], groups: [], overrides: [] });

    const res = await pending;
    expect(res.resourceId).toBe('sec-1');
  });

  it('revokes direct access or blocks inherited access with blockInherited query param', async () => {
    const pending = firstValueFrom(client.revokeUserAccess('SECRET', 'sec-1', 'user-1', true));
    const req = http.expectOne(
      (r) =>
        r.url === 'http://localhost:8080/api/v1/access/SECRET/sec-1/users/user-1' &&
        r.params.get('blockInherited') === 'true',
    );
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
    await pending;
  });
});
