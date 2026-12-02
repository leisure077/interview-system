"use client";

import { useCallback, useEffect, useRef, useState } from "react";

const AUTO_HIDE_DELAY_MS = 3000;
const HOVER_OUT_DELAY_MS = 2800;

export interface UseOrbHiddenParams {
  snappedSide: "left" | "right" | null;
  dragging: boolean;
  panelOpen: boolean;
  suppressAutoHide: boolean;
}

export interface UseOrbHiddenReturn {
  isHidden: boolean;
  handleHoverEnter: () => void;
  handleHoverLeave: () => void;
  forceReveal: (durationMs?: number) => void;
  releaseForceReveal: () => void;
}

export function useOrbHidden(params: UseOrbHiddenParams): UseOrbHiddenReturn {
  const { snappedSide, dragging, panelOpen, suppressAutoHide } = params;

  const [isHidden, setIsHidden] = useState(false);

  const autoHideTimerRef = useRef<number | null>(null);
  const forceTimerRef = useRef<number | null>(null);
  const forceActiveRef = useRef(false);

  const clearAutoHide = useCallback(() => {
    if (autoHideTimerRef.current !== null) {
      window.clearTimeout(autoHideTimerRef.current);
      autoHideTimerRef.current = null;
    }
  }, []);

  const clearForce = useCallback(() => {
    if (forceTimerRef.current !== null) {
      window.clearTimeout(forceTimerRef.current);
      forceTimerRef.current = null;
    }
  }, []);

  const scheduleHide = useCallback(
    (delayMs: number) => {
      clearAutoHide();
      if (!snappedSide || dragging || panelOpen || forceActiveRef.current || suppressAutoHide) {
        return;
      }
      autoHideTimerRef.current = window.setTimeout(() => {
        setIsHidden(true);
        autoHideTimerRef.current = null;
      }, delayMs);
    },
    [snappedSide, dragging, panelOpen, suppressAutoHide, clearAutoHide],
  );

  const show = useCallback(() => {
    clearAutoHide();
    setIsHidden(false);
  }, [clearAutoHide]);

  useEffect(() => {
    if (dragging || panelOpen || forceActiveRef.current || suppressAutoHide) {
      show();
      return;
    }
    if (!snappedSide) {
      show();
      return;
    }
    scheduleHide(AUTO_HIDE_DELAY_MS);
    return () => clearAutoHide();
  }, [snappedSide, dragging, panelOpen, suppressAutoHide, show, scheduleHide, clearAutoHide]);

  useEffect(() => {
    return () => {
      clearAutoHide();
      clearForce();
    };
  }, [clearAutoHide, clearForce]);

  const handleHoverEnter = useCallback(() => {
    show();
  }, [show]);

  const handleHoverLeave = useCallback(() => {
    scheduleHide(HOVER_OUT_DELAY_MS);
  }, [scheduleHide]);

  const forceReveal = useCallback(
    (durationMs?: number) => {
      clearForce();
      forceActiveRef.current = true;
      show();
      if (typeof durationMs === "number" && durationMs > 0) {
        forceTimerRef.current = window.setTimeout(() => {
          forceActiveRef.current = false;
          forceTimerRef.current = null;
          scheduleHide(AUTO_HIDE_DELAY_MS);
        }, durationMs);
      }
    },
    [clearForce, show, scheduleHide],
  );

  const releaseForceReveal = useCallback(() => {
    clearForce();
    forceActiveRef.current = false;
    scheduleHide(AUTO_HIDE_DELAY_MS);
  }, [clearForce, scheduleHide]);

  return {
    isHidden,
    handleHoverEnter,
    handleHoverLeave,
    forceReveal,
    releaseForceReveal,
  };
}
