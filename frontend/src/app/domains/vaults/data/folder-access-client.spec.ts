import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { FolderAccessClient } from './folder-access-client';

const BASE = '/api/v1/vaults/vault-1/folders/folder-1/members';

describe('FolderAccessClient', () => {
  let client: FolderAccessClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(FolderAccessClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists the users with their own access on the folder', async () => {
    const users = firstValueFrom(client.users('vault-1', 'folder-1'));
    const request = http.expectOne(BASE);

    expect(request.request.method).toBe('GET');
    request.flush([{ userId: 'u-1', email: 'bob@example.com', accessLevel: 'READ' }]);

    expect((await users)[0].email).toBe('bob@example.com');
  });

  it('can hide the folder from a user with NO_ACCESS', async () => {
    const added = firstValueFrom(client.addUser('vault-1', 'folder-1', 'bob@example.com', 'NO_ACCESS'));
    const request = http.expectOne(BASE);

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ email: 'bob@example.com', accessLevel: 'NO_ACCESS', expiresAt: null });
    request.flush({ userId: 'u-1', email: 'bob@example.com', accessLevel: 'NO_ACCESS' });

    expect((await added).accessLevel).toBe('NO_ACCESS');
  });

  it('gives a group a level on the folder', async () => {
    const set = firstValueFrom(client.setGroupLevel('vault-1', 'folder-1', 'g-1', 'WRITE'));
    const request = http.expectOne(`${BASE}/groups/g-1`);

    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ accessLevel: 'WRITE', expiresAt: null });
    request.flush({ groupId: 'g-1', name: 'DevOps', accessLevel: 'WRITE' });

    expect((await set).name).toBe('DevOps');
  });

  it('removes a group from the folder', async () => {
    const removed = firstValueFrom(client.removeGroup('vault-1', 'folder-1', 'g-1'));
    const request = http.expectOne(`${BASE}/groups/g-1`);

    expect(request.request.method).toBe('DELETE');
    request.flush(null);

    await removed;
  });
});