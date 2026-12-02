"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { usePathname } from "next/navigation";
import { AiScene } from "@/stores/aiHost";

export interface RouteContext {
  scene: AiScene;
  pathname: string;
  questionId?: number;
  questionBankId?: number;
  topic?: string;
  search: string;
}

const DEBOUNCE_MS = 300;

export function parseRouteContext(pathname: string, searchStr: string): RouteContext {
  let topic: string | undefined;
  try {
    const sp = new URLSearchParams(searchStr);
    topic = sp.get("topic") ?? undefined;
  } catch {
    topic = undefined;
  }

  // ═══════════════════════════════════════════════════════════════
  // 路由匹配必须按"路径具体度"严格排序：越具体的越先判。
  // 关键规则：
  //   1. /question/\d+ （做题页）必须先于 /questions （题库列表），
  //      否则 /question/123 会被误判成 questions 场景。
  //   2. /bank/\d+/question/\d+ （题库内做题）必须先于 /bank/\d+ （题库详情）。
  //   3. /questions 用全等 === ，不用 startsWith 或正则，避免前缀误伤。
  // ═══════════════════════════════════════════════════════════════

  if (pathname === "/" || pathname === "") {
    return { scene: "home", pathname, search: searchStr };
  }

  // —— 最具体的"题库内做题"先判 ——
  const mBankQ = pathname.match(/^\/bank\/(\d+)\/question\/(\d+)\/?$/);
  if (mBankQ) {
    return {
      scene: "question",
      pathname,
      search: searchStr,
      questionBankId: Number(mBankQ[1]),
      questionId: Number(mBankQ[2]),
    };
  }

  // —— 次具体的"独立做题页" ——
  const mQ = pathname.match(/^\/question\/(\d+)\/?$/);
  if (mQ) {
    return { scene: "question", pathname, search: searchStr, questionId: Number(mQ[1]) };
  }

  // —— "题库详情页"（裸 /bank/:id，不允许后面再跟子路径）——
  const mBank = pathname.match(/^\/bank\/(\d+)\/?$/);
  if (mBank) {
    return {
      scene: "questions",
      pathname,
      search: searchStr,
      questionBankId: Number(mBank[1]),
    };
  }

  // —— "题库列表页"用全等，绝对不被 /question/... 前缀误伤 ——
  if (pathname === "/questions" || pathname === "/questions/") {
    return { scene: "questions", pathname, search: searchStr };
  }

  if (pathname === "/interview" || pathname.startsWith("/interview/")) {
    return { scene: "interview", pathname, search: searchStr, topic };
  }

  if (pathname.startsWith("/ai/solve") || pathname === "/ai/chat" || pathname.startsWith("/ai/interview")) {
    return { scene: "generic", pathname, search: searchStr };
  }

  return { scene: "generic", pathname, search: searchStr };
}

export function useRouteContext(): RouteContext {
  const pathname = usePathname();

  const [debounced, setDebounced] = useState<RouteContext>(() => {
    const initialSearch =
      typeof window !== "undefined" ? window.location.search : "";
    return parseRouteContext(pathname, initialSearch);
  });

  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    const searchStr =
      typeof window !== "undefined" ? window.location.search : "";

    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
    }

    timerRef.current = window.setTimeout(() => {
      setDebounced(parseRouteContext(pathname, searchStr));
      timerRef.current = null;
    }, DEBOUNCE_MS);

    return () => {
      if (timerRef.current !== null) {
        window.clearTimeout(timerRef.current);
        timerRef.current = null;
      }
    };
  }, [pathname]);

  useEffect(() => {
    return () => {
      if (timerRef.current !== null) {
        window.clearTimeout(timerRef.current);
        timerRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    const handlePop = () => {
      const searchStr =
        typeof window !== "undefined" ? window.location.search : "";
      setDebounced(parseRouteContext(pathname, searchStr));
    };
    window.addEventListener("popstate", handlePop);
    window.addEventListener("hashchange", handlePop);
    return () => {
      window.removeEventListener("popstate", handlePop);
      window.removeEventListener("hashchange", handlePop);
    };
  }, [pathname]);

  return useMemo(() => debounced, [debounced]);
}
