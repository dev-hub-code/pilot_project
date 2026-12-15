"use client";

import { useEffect, useState } from "react";
import { Provider } from "react-redux";
import { sessionReceived, type ClientSession } from "@/store/session-slice";
import { watchSidebarStorage } from "@/store/sidebar-slice";
import { makeStore } from "@/store/store";

/**
 * Gives the signed-in frame its Redux store, filled with what the server already knows: the session and the unread
 * count. The layout stays mounted across navigation, so the store does too; a fresh server render (router.refresh,
 * a renewed token) passes a new session, which is copied in.
 */
export function StoreProvider({ session, unread, children }: {
  session: ClientSession;
  unread: number;
  children: React.ReactNode;
}) {
  const [store] = useState(() => makeStore({ session: { user: session }, notifications: { unread } }));

  useEffect(() => {
    store.dispatch(sessionReceived(session));
  }, [store, session]);

  useEffect(() => watchSidebarStorage(store.dispatch), [store]);

  return <Provider store={store}>{children}</Provider>;
}
