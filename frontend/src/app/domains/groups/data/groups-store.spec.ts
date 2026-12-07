import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTestBackend } from '@app-testing/test-backend';
import { Group, GroupMember } from '@app/groups/models/group';
import { GroupsStore } from './groups-store';

const tick = () => new Promise((resolve) => setTimeout(resolve));
const BASE = '/api/v1/groups';

const GROUP: Group = {
  id: 'g1',
  name: 'Backend Team',
  description: 'Java and Spring',
  memberCount: 1,
  createdAt: '2026-12-07T10:00:00Z',
  updatedAt: '2026-12-07T10:00:00Z',
};

const ALICE: GroupMember = { userId: 'u1', email: 'alice@example.com', addedAt: '2026-12-07T10:00:00Z' };
const BOB: GroupMember = { userId: 'u2', email: 'bob@example.com', addedAt: '2026-12-07T11:00:00Z' };

describe('GroupsStore', () => {
  let store: GroupsStore;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [GroupsStore, ...provideTestBackend()] });
    store = TestBed.inject(GroupsStore);
    http = TestBed.inject(HttpTestingController);

    const loaded = store.load();
    http.expectOne(BASE).flush([GROUP]);
    await loaded;
  });

  afterEach(() => http.verify());

  async function selectBackendTeam(): Promise<void> {
    const selecting = store.select('g1');
    http.expectOne(`${BASE}/g1/members`).flush([ALICE]);
    await selecting;
  }

  it('loads the groups and the members of the selected group', async () => {
    expect(store.groups()).toEqual([GROUP]);
    expect(store.selected()).toBeNull();

    await selectBackendTeam();

    expect(store.selected()).toEqual(GROUP);
    expect(store.members()).toEqual([ALICE]);
    expect(store.memberIds().has('u1')).toBe(true);
  });

  it('creates a group, reloads the list and selects the new group', async () => {
    const devOps: Group = { ...GROUP, id: 'g2', name: 'DevOps', memberCount: 0 };
    const created = store.create({ name: 'DevOps', description: null });
    http.expectOne({ method: 'POST', url: BASE }).flush(devOps);
    await tick();
    http.expectOne({ method: 'GET', url: BASE }).flush([GROUP, devOps]);
    await tick();
    http.expectOne({ method: 'GET', url: `${BASE}/g2/members` }).flush([]);

    expect(await created).toBe(true);
    expect(store.groups().length).toBe(2);
    expect(store.selectedId()).toBe('g2');
  });

  it('explains that a group name is already taken', async () => {
    const created = store.create({ name: 'backend team', description: null });
    http
      .expectOne({ method: 'POST', url: BASE })
      .flush({ code: 'GROUP_NAME_ALREADY_EXISTS' }, { status: 409, statusText: 'Conflict' });

    expect(await created).toBe(false);
    expect(store.saveError()).toBe('A group with this name already exists.');
    expect(store.saving()).toBe(false);
  });

  it('adds a member and reloads the counts and the members', async () => {
    await selectBackendTeam();

    const adding = store.addMember('u2');
    const post = http.expectOne({ method: 'POST', url: `${BASE}/g1/members` });
    expect(post.request.body).toEqual({ userId: 'u2' });
    post.flush(BOB);
    await tick();
    http.expectOne({ method: 'GET', url: BASE }).flush([{ ...GROUP, memberCount: 2 }]);
    await tick();
    http.expectOne({ method: 'GET', url: `${BASE}/g1/members` }).flush([ALICE, BOB]);

    expect(await adding).toBe(true);
    expect(store.memberIds().has('u2')).toBe(true);
    expect(store.selected()?.memberCount).toBe(2);
  });

  it('clears the selection when the selected group is deleted', async () => {
    await selectBackendTeam();

    const removing = store.remove('g1');
    http.expectOne({ method: 'DELETE', url: `${BASE}/g1` }).flush(null);
    await tick();
    http.expectOne({ method: 'GET', url: BASE }).flush([]);

    expect(await removing).toBe(true);
    expect(store.selected()).toBeNull();
    expect(store.members()).toEqual([]);
  });
});
