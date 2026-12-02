"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { RootState } from "@/stores";
import { openPanel, OrbPosition } from "@/stores/aiHost";
import MoShi, { MoShiMood } from "@/components/AiAssistant/MoShi";
import { useOrbPosition } from "@/ai-host/useOrbPosition";
import { useOrbHidden } from "@/ai-host/useOrbHidden";
import "./styles/floating-orb.css";

const ORB_SIZE = 118;
const CLICK_THRESHOLD_PX = 5;

const POKE_LINES = [
  "来啦来啦～",
  "墨师在，随时开讲！",
  "戳我一下，思路就来～",
  "这道题交给我！",
  "别戳啦，快告诉我哪儿不会～",
];

interface FloatingOrbProps {
  sending?: boolean;
  mood?: MoShiMood;
  bubbleText?: string;
}

export default function FloatingOrb(props: FloatingOrbProps) {
  const { sending = false, mood = "idle", bubbleText } = props;
  const dispatch = useDispatch();

  const position: OrbPosition = useSelector((state: RootState) => state.aiHost.orb);
  const panelOpen = useSelector((state: RootState) => state.aiHost.panelOpen);

  const { dragging, startDrag, moveDrag, endDrag, suppressAutoHide } = useOrbPosition();

  const { isHidden, handleHoverEnter, handleHoverLeave, forceReveal, releaseForceReveal } = useOrbHidden({
    snappedSide: position.snappedSide,
    dragging,
    panelOpen,
    suppressAutoHide,
  });

  const [isHovered, setIsHovered] = useState(false);
  const [pokeLine, setPokeLine] = useState<string | null>(null);

  const startCoordRef = useRef<{ x: number; y: number } | null>(null);
  const bounceTimerRef = useRef<number>();
  const wrapperRef = useRef<HTMLDivElement>(null);
  const outerRef = useRef<HTMLDivElement>(null);

  // ---- CSS 变量驱动 transform（写在外层：气泡与墨师共用同一锚点） ----
  useEffect(() => {
    const outer = outerRef.current;
    if (!outer) return;
    const orbX = position.xRatio * window.innerWidth - ORB_SIZE / 2;
    const orbY = position.yRatio * window.innerHeight - ORB_SIZE / 2;
    outer.style.setProperty("--orb-x", `${orbX}px`);
    outer.style.setProperty("--orb-y", `${orbY}px`);
  }, [position.xRatio, position.yRatio]);

  // ---- 面板关闭后释放 forceReveal ----
  useEffect(() => {
    if (!panelOpen) {
      releaseForceReveal();
    }
  }, [panelOpen, releaseForceReveal]);

  // ---- 卸载清理 ----
  useEffect(() => {
    return () => {
      if (bounceTimerRef.current) window.clearTimeout(bounceTimerRef.current);
    };
  }, []);

  // ---- 触发面板打开 ----
  const triggerOpenPanel = useCallback(() => {
    setIsHovered(false);
    forceReveal();
    setPokeLine(POKE_LINES[Math.floor(Math.random() * POKE_LINES.length)]);

    const wrapper = wrapperRef.current;
    if (wrapper) {
      wrapper.classList.remove("is-bouncing");
      void wrapper.offsetWidth;
      wrapper.classList.add("is-bouncing");
    }

    bounceTimerRef.current = window.setTimeout(() => {
      dispatch(openPanel());
    }, 260);
  }, [dispatch, forceReveal]);

  // ---- Pointer Events ----
  const handlePointerDown = useCallback(
    (e: React.PointerEvent<HTMLButtonElement>) => {
      e.preventDefault();
      setIsHovered(false);
      startCoordRef.current = { x: e.clientX, y: e.clientY };
      if (e.currentTarget.setPointerCapture) {
        try {
          e.currentTarget.setPointerCapture(e.pointerId);
        } catch {
          /* ignore */
        }
      }
      startDrag(e.clientX, e.clientY);
    },
    [startDrag],
  );

  const handlePointerMove = useCallback(
    (e: React.PointerEvent<HTMLButtonElement>) => {
      moveDrag(e.clientX, e.clientY);
    },
    [moveDrag],
  );

  const handlePointerUp = useCallback(
    (e: React.PointerEvent<HTMLButtonElement>) => {
      endDrag();
      const start = startCoordRef.current;
      if (start) {
        const dx = e.clientX - start.x;
        const dy = e.clientY - start.y;
        if (Math.hypot(dx, dy) < CLICK_THRESHOLD_PX) {
          triggerOpenPanel();
        }
      }
      startCoordRef.current = null;
    },
    [endDrag, triggerOpenPanel],
  );

  const handlePointerCancel = useCallback(() => {
    endDrag();
    startCoordRef.current = null;
  }, [endDrag]);

  const handleOuterMouseEnter = useCallback(() => {
    setIsHovered(true);
    handleHoverEnter();
  }, [handleHoverEnter]);

  const handleOuterMouseLeave = useCallback(() => {
    setIsHovered(false);
    handleHoverLeave();
  }, [handleHoverLeave]);

  // ---- Bubble visibility (pure hover-driven) ----
  const bubbleVisible = isHovered && !isHidden && !panelOpen && !dragging;

  // ---- class ----
  const outerClasses = [
    "floating-orb",
    dragging ? "is-dragging" : "",
    isHidden ? "is-hidden" : "",
    sending ? "is-busy" : "",
    panelOpen ? "is-panel-open" : "",
  ].filter(Boolean);

  const dataAttrs: Record<string, string> = {};
  if (position.snappedSide) dataAttrs["data-side"] = position.snappedSide;

  const bubbleDefault = bubbleText ?? "同学，有需要喊我喔～";

  return (
    <div
      ref={outerRef}
      className={outerClasses.join(" ")}
      {...dataAttrs}
      onMouseEnter={handleOuterMouseEnter}
      onMouseLeave={handleOuterMouseLeave}
    >
      {/* 气泡：外层直接子元素，absolute 定位不受内层 transform 影响 */}
      <div
        className={`floating-orb-bubble ${bubbleVisible ? "is-visible" : ""}`}
        role="button"
        tabIndex={0}
        onClick={triggerOpenPanel}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            triggerOpenPanel();
          }
        }}
      >
        <button
          type="button"
          className="floating-orb-bubble-close"
          aria-label="关闭提示"
          onClick={(e) => {
            e.stopPropagation();
            setIsHovered(false);
          }}
        >
          ×
        </button>
        {pokeLine ?? bubbleDefault}
      </div>

      {/* 中层包装：transform 在这里 */}
      <div ref={wrapperRef} className="floating-orb-drag-wrapper">
        <button
          type="button"
          className="floating-orb-mascot"
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onPointerCancel={handlePointerCancel}
          title="墨师 · AI 陪练"
          aria-label="墨师 · AI 陪练"
        >
          <MoShi mood={mood} size={ORB_SIZE} />
        </button>
      </div>
    </div>
  );
}
