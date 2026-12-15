import { createListenerMiddleware, createSlice, isAnyOf, type PayloadAction } from "@reduxjs/toolkit";

/** Whether the wide-screen menu is folded to a rail of icons. Remembered on this device in localStorage. */
export interface SidebarState {
  collapsed: boolean;
}

// The server cannot see localStorage, so every page renders open; StoreProvider loads the saved choice once mounted.
const initialState: SidebarState = { collapsed: false };

const sidebarSlice = createSlice({
  name: "sidebar",
  initialState,
  reducers: {
    collapsedToggled(state) {
      state.collapsed = !state.collapsed;
    },
    collapsedSet(state, action: PayloadAction<boolean>) {
      state.collapsed = action.payload;
    },
    /** The saved choice, read from storage: on load, and when another tab changes it. Not written back. */
    collapsedLoaded(state, action: PayloadAction<boolean>) {
      state.collapsed = action.payload;
    },
  },
  selectors: {
    selectSidebarCollapsed: (state) => state.collapsed,
  },
});

export const { collapsedToggled, collapsedSet, collapsedLoaded } = sidebarSlice.actions;
export const { selectSidebarCollapsed } = sidebarSlice.selectors;
export default sidebarSlice;

const KEY = "sidebar-collapsed";

export function readCollapsed(): boolean {
  try {
    return localStorage.getItem(KEY) === "1";
  } catch {
    return false; // Storage can be blocked; the panel then starts open.
  }
}

/** Saves the user's own changes, so the next page load and other tabs start the same way. */
export const sidebarPersistence = createListenerMiddleware();
sidebarPersistence.startListening({
  matcher: isAnyOf(collapsedToggled, collapsedSet),
  effect: (_action, api) => {
    const { sidebar } = api.getState() as { sidebar: SidebarState };
    try {
      localStorage.setItem(KEY, sidebar.collapsed ? "1" : "0");
    } catch {
      // The choice just lasts until the next page load.
    }
  },
});

/** Loads the saved choice and follows changes made in other tabs. Returns the unsubscribe. */
export function watchSidebarStorage(dispatch: (action: ReturnType<typeof collapsedLoaded>) => unknown): () => void {
  dispatch(collapsedLoaded(readCollapsed()));
  const onStorage = (event: StorageEvent) => {
    if (event.key === KEY || event.key === null) dispatch(collapsedLoaded(readCollapsed()));
  };
  window.addEventListener("storage", onStorage);
  return () => window.removeEventListener("storage", onStorage);
}
