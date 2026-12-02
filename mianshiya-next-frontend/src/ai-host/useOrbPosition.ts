"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { RootState } from "@/stores";
import { setOrbPosition, snapOrb, OrbPosition } from "@/stores/aiHost";

/** 拖拽松手时，中心距边缘小于这个像素值即吸附 */
const SNAP_THRESHOLD_PX = 40;
/** 吸附到边缘后，orb 中心距离边缘的最终 px（边距） */
const EDGE_PADDING_PX = 8;
/** 拖拽位移阈值：累计移动小于该值不算拖拽，视为点击 */
const DRAG_THRESHOLD_PX = 5;

export interface UseOrbPositionReturn {
  position: OrbPosition;
  dragging: boolean;
  startDrag: (clientX: number, clientY: number) => void;
  moveDrag: (clientX: number, clientY: number) => void;
  endDrag: () => void;
  suppressAutoHide: boolean;
  releaseSuppress: () => void;
}

export function useOrbPosition(): UseOrbPositionReturn {
  const dispatch = useDispatch();
  const position = useSelector((state: RootState) => state.aiHost.orb);

  const [dragging, setDragging] = useState(false);
  // 初始不屏蔽自动隐藏：吸附到边缘后静止 3s 自动半隐藏「探头」
  const [suppressAutoHide, setSuppressAutoHide] = useState(false);

  const dragStateRef = useRef({
    active: false,
    startX: 0,
    startY: 0,
    totalDx: 0,
    totalDy: 0,
    currentClientX: 0,
    currentClientY: 0,
    rafId: 0,
  });

  // ---- Resize 监听 ----
  useEffect(() => {
    function clampOnResize() {
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      if (vw === 0 || vh === 0) return;

      const clampedX = Math.min(Math.max(position.xRatio, 0.05), 0.98);
      const clampedY = Math.min(Math.max(position.yRatio, 0.08), 0.95);

      let newSide = position.snappedSide;
      if (newSide === "left" && clampedX < 0.05) newSide = null;
      if (newSide === "right" && clampedX > 0.95) newSide = null;

      if (
        clampedX !== position.xRatio ||
        clampedY !== position.yRatio ||
        newSide !== position.snappedSide
      ) {
        dispatch(snapOrb({ xRatio: clampedX, yRatio: clampedY, snappedSide: newSide }));
      }
    }

    window.addEventListener("resize", clampOnResize);
    return () => window.removeEventListener("resize", clampOnResize);
  }, [position.xRatio, position.yRatio, position.snappedSide, dispatch]);

  const startDrag = useCallback((clientX: number, clientY: number) => {
    const st = dragStateRef.current;
    st.active = true;
    st.startX = clientX;
    st.startY = clientY;
    st.totalDx = 0;
    st.totalDy = 0;
    st.currentClientX = clientX;
    st.currentClientY = clientY;
    st.rafId = 0;
    setSuppressAutoHide(false);
  }, []);

  const moveDrag = useCallback((clientX: number, clientY: number) => {
    const st = dragStateRef.current;
    if (!st.active) return;

    st.totalDx = clientX - st.startX;
    st.totalDy = clientY - st.startY;
    st.currentClientX = clientX;
    st.currentClientY = clientY;

    if (!dragging && Math.hypot(st.totalDx, st.totalDy) >= DRAG_THRESHOLD_PX) {
      setDragging(true);
    }

    if (st.rafId) cancelAnimationFrame(st.rafId);
    st.rafId = requestAnimationFrame(() => {
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      if (vw === 0 || vh === 0) return;
      const newX = Math.min(Math.max(clientX / vw, 0.02), 0.98);
      const newY = Math.min(Math.max(clientY / vh, 0.05), 0.95);
      dispatch(setOrbPosition({ xRatio: newX, yRatio: newY, snappedSide: null }));
    });
  }, [dragging, dispatch]);

  const endDrag = useCallback(() => {
    const st = dragStateRef.current;
    if (!st.active) return;
    st.active = false;

    if (st.rafId) {
      cancelAnimationFrame(st.rafId);
      st.rafId = 0;
    }

    const wasDragging = dragging || Math.hypot(st.totalDx, st.totalDy) >= DRAG_THRESHOLD_PX;
    setDragging(false);

    if (!wasDragging) return;

    const vw = window.innerWidth;
    const vh = window.innerHeight;
    if (vw === 0 || vh === 0) return;

    const finalXRatio = Math.min(Math.max(st.currentClientX / vw, 0.02), 0.98);
    const finalYRatio = Math.min(Math.max(st.currentClientY / vh, 0.05), 0.95);

    const centerPx = finalXRatio * vw;
    const fromLeft = centerPx;
    const fromRight = vw - centerPx;

    let snappedSide: "left" | "right" | null = null;
    let finalRatioX = finalXRatio;

    if (fromLeft < SNAP_THRESHOLD_PX) {
      snappedSide = "left";
      finalRatioX = EDGE_PADDING_PX / vw;
    } else if (fromRight < SNAP_THRESHOLD_PX) {
      snappedSide = "right";
      finalRatioX = (vw - EDGE_PADDING_PX) / vw;
    }

    dispatch(
      snapOrb({
        xRatio: Math.min(Math.max(finalRatioX, 0.02), 0.98),
        yRatio: finalYRatio,
        snappedSide,
      }),
    );
  }, [dragging, dispatch]);

  const releaseSuppress = useCallback(() => setSuppressAutoHide(false), []);

  return {
    position,
    dragging,
    startDrag,
    moveDrag,
    endDrag,
    suppressAutoHide,
    releaseSuppress,
  };
}
