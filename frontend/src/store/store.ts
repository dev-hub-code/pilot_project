import { combineSlices, configureStore } from "@reduxjs/toolkit";
import notificationsSlice, { type NotificationsState } from "@/store/notifications-slice";
import sessionSlice, { type SessionState } from "@/store/session-slice";
import sidebarSlice, { sidebarPersistence } from "@/store/sidebar-slice";

const rootReducer = combineSlices(sessionSlice, sidebarSlice, notificationsSlice);

export type RootState = ReturnType<typeof rootReducer>;

/** What the server knows when it renders the page; the rest starts from each slice's defaults. */
export interface PreloadedState {
  session?: SessionState;
  notifications?: Partial<NotificationsState>;
}

/**
 * A new store for each signed-in frame. Never share one at module level: on the server that would leak one user's
 * state into another's page.
 */
export function makeStore(preloaded: PreloadedState = {}) {
  return configureStore({
    reducer: rootReducer,
    preloadedState: {
      session: preloaded.session ?? sessionSlice.getInitialState(),
      sidebar: sidebarSlice.getInitialState(),
      notifications: { ...notificationsSlice.getInitialState(), ...preloaded.notifications },
    },
    middleware: (getDefault) => getDefault().prepend(sidebarPersistence.middleware),
  });
}

export type AppStore = ReturnType<typeof makeStore>;
export type AppDispatch = AppStore["dispatch"];
