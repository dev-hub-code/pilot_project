import { createAsyncThunk, createSlice, type PayloadAction } from "@reduxjs/toolkit";
import { readAllNotificationsAction } from "@/features/notifications/actions";
import type { AppNotification } from "@/types/support";

/** The header bell's data: the unread count, and the latest notifications once its popup has been opened. */
export interface NotificationsState {
  unread: number;
  recent: { items: AppNotification[]; loadedAt: number } | null;
  /** The last attempt to load the latest notifications failed. */
  failed: boolean;
}

const initialState: NotificationsState = { unread: 0, recent: null, failed: false };

/**
 * The current unread count, or null when it could not be read (offline, server restarting). A session that has ended
 * (signed in on another device, signed out elsewhere) leaves the page for sign-in: the poll is how an open page notices.
 */
export const fetchUnread = createAsyncThunk("notifications/fetchUnread", async (): Promise<number | null> => {
  try {
    const response = await fetch("/notifications/unread", { cache: "no-store" });
    if (response.status === 401 || response.redirected) {
      // A full page load, as on sign-out: the client router's copies of signed-in pages go with it.
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.assign("/session-expired");
      return null;
    }
    if (!response.ok) return null;
    const body = (await response.json()) as { unread: number | null };
    return typeof body.unread === "number" ? body.unread : null;
  } catch {
    return null;
  }
});

export const fetchRecent = createAsyncThunk(
  "notifications/fetchRecent",
  async (): Promise<{ items: AppNotification[]; unread: number; loadedAt: number } | null> => {
    try {
      const response = await fetch("/notifications/recent", { cache: "no-store" });
      if (!response.ok) return null;
      const body = (await response.json()) as { items: AppNotification[]; unread: number };
      return { ...body, loadedAt: Date.now() };
    } catch {
      return null;
    }
  },
);

export const markAllRead = createAsyncThunk("notifications/markAllRead", async () => {
  await readAllNotificationsAction();
});

const notificationsSlice = createSlice({
  name: "notifications",
  initialState,
  reducers: {
    unreadSet(state, action: PayloadAction<number>) {
      state.unread = action.payload;
    },
    /** Shows a clicked notification as read straight away; its form marks it read on the server and opens its page. */
    notificationRead(state, action: PayloadAction<string>) {
      const item = state.recent?.items.find((n) => n.id === action.payload);
      if (!item || item.read) return;
      item.read = true;
      state.unread = Math.max(0, state.unread - 1);
    },
  },
  extraReducers: (builder) => {
    builder
      .addCase(fetchUnread.fulfilled, (state, action) => {
        if (action.payload !== null) state.unread = action.payload;
      })
      .addCase(fetchRecent.fulfilled, (state, action) => {
        state.failed = action.payload === null;
        if (action.payload) {
          state.recent = { items: action.payload.items, loadedAt: action.payload.loadedAt };
          state.unread = action.payload.unread;
        }
      })
      .addCase(markAllRead.fulfilled, (state) => {
        state.unread = 0;
        state.recent?.items.forEach((n) => { n.read = true; });
      });
  },
  selectors: {
    selectUnread: (state) => state.unread,
    selectRecent: (state) => state.recent,
    selectRecentFailed: (state) => state.failed,
  },
});

export const { unreadSet, notificationRead } = notificationsSlice.actions;
export const { selectUnread, selectRecent, selectRecentFailed } = notificationsSlice.selectors;
export default notificationsSlice;
