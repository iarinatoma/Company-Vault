/** Shape of the backend's `GroupResponse`. */
export interface Group {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
  readonly memberCount: number;
  readonly createdAt: string;
  readonly updatedAt: string;
}

/** Create and rename share one shape; an empty description removes it. */
export interface GroupInput {
  readonly name: string;
  readonly description: string | null;
}

/** Shape of the backend's `GroupMemberResponse`. */
export interface GroupMember {
  readonly userId: string;
  readonly email: string;
  readonly addedAt: string;
}
