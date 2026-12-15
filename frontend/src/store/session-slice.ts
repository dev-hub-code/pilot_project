import { createSlice, type PayloadAction } from "@reduxjs/toolkit";

/**
 * What client components may know about the signed-in user: the verified access token's claims, minus the session id.
 * The server sets it (see StoreProvider); the browser never reads the token itself, and the backend still checks every
 * permission on every call, so this is for showing and hiding UI only.
 */
export interface ClientSession {
  userId: string;
  roles: string[];
  permissions: string[];
  passwordChangeRequired: boolean;
  /** Seconds since the epoch, as in the token. */
  expiresAt: number;
}

export interface SessionState {
  user: ClientSession | null;
}

const initialState: SessionState = { user: null };

const sessionSlice = createSlice({
  name: "session",
  initialState,
  reducers: {
    sessionReceived(state, action: PayloadAction<ClientSession>) {
      state.user = action.payload;
    },
    sessionCleared(state) {
      state.user = null;
    },
  },
  selectors: {
    selectSession: (state) => state.user,
    selectPermissions: (state) => state.user?.permissions ?? [],
  },
});

export const { sessionReceived, sessionCleared } = sessionSlice.actions;
export const { selectSession, selectPermissions } = sessionSlice.selectors;
export default sessionSlice;
