import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { AccessRequestsClient } from './access-requests-client';

const BASE = '/api/v1/access-requests';

describe('AccessRequestsClient', () => {
  let client: AccessRequestsClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(AccessRequestsClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('asks for access with level, reason and end date', async () => {
    const input = {
      resourceType: 'VAULT' as const,
      resourceId: 'vault-1',
      accessLevel: 'WRITE' as const,
      reason: 'Migration week',
      until: '2026-12-15T22:59:59.000Z',
    };
    const created = firstValueFrom(client.create(input));
    const request = http.expectOne(BASE);

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(input);
    request.flush({ id: 'req-1', status: 'PENDING' });

    expect((await created).status).toBe('PENDING');
  });

  it('loads the open requests of a vault and decides them', async () => {
    const pending = firstValueFrom(client.pending('vault-1'));
    http.expectOne({ method: 'GET', url: `${BASE}/vaults/vault-1` }).flush([{ id: 'req-1' }]);
    expect((await pending).length).toBe(1);

    const approved = firstValueFrom(client.approve('req-1'));
    http.expectOne({ method: 'POST', url: `${BASE}/req-1/approve` }).flush({ id: 'req-1', status: 'APPROVED' });
    expect((await approved).status).toBe('APPROVED');

    const denied = firstValueFrom(client.deny('req-2'));
    http.expectOne({ method: 'POST', url: `${BASE}/req-2/deny` }).flush({ id: 'req-2', status: 'DENIED' });
    expect((await denied).status).toBe('DENIED');
  });

  it('lists and withdraws one\'s own requests', async () => {
    const mine = firstValueFrom(client.mine());
    http.expectOne({ method: 'GET', url: `${BASE}/mine` }).flush([]);
    expect(await mine).toEqual([]);

    const withdrawn = firstValueFrom(client.withdraw('req-1'));
    http.expectOne({ method: 'POST', url: `${BASE}/req-1/withdraw` }).flush({ id: 'req-1', status: 'WITHDRAWN' });
    expect((await withdrawn).status).toBe('WITHDRAWN');
  });
});
