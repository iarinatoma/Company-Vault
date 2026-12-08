import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { provideTestBackend } from '@app-testing/test-backend';
import { GroupsClient } from './groups-client';

const BASE = '/api/v1/groups';

describe('GroupsClient', () => {
  let client: GroupsClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideTestBackend() });
    client = TestBed.inject(GroupsClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists, creates, renames and deletes groups', async () => {
    const listed = firstValueFrom(client.list());
    const list = http.expectOne(BASE);
    expect(list.request.method).toBe('GET');
    list.flush([]);
    expect(await listed).toEqual([]);

    const created = firstValueFrom(client.create({ name: 'DevOps', description: null }));
    const post = http.expectOne(BASE);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ name: 'DevOps', description: null });
    post.flush({ id: 'g1' });
    await created;

    const updated = firstValueFrom(client.update('g1', { name: 'Ops', description: 'On call' }));
    const put = http.expectOne(`${BASE}/g1`);
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ name: 'Ops', description: 'On call' });
    put.flush({ id: 'g1' });
    await updated;

    const deleted = firstValueFrom(client.delete('g1'));
    const del = http.expectOne(`${BASE}/g1`);
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await deleted;
  });

  it('lists, adds and removes members of a group', async () => {
    const listed = firstValueFrom(client.members('g1'));
    http.expectOne(`${BASE}/g1/members`).flush([]);
    expect(await listed).toEqual([]);

    const added = firstValueFrom(client.addMember('g1', 'u1'));
    const post = http.expectOne(`${BASE}/g1/members`);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ userId: 'u1' });
    post.flush({ userId: 'u1', email: 'alice@example.com', addedAt: '2026-12-07T10:00:00Z' });
    await added;

    const removed = firstValueFrom(client.removeMember('g1', 'u1'));
    const del = http.expectOne(`${BASE}/g1/members/u1`);
    expect(del.request.method).toBe('DELETE');
    del.flush(null);
    await removed;
  });
});
