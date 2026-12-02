import { createSlice, PayloadAction } from "@reduxjs/toolkit";

// ---- 类型 ----

export type AiScene = "home" | "questions" | "question" | "interview" | "generic";
export type PanelForm = "drawer" | "embedded" | "fullscreen";

export interface OrbPosition {
  /** 屏幕宽度比例 0-1（存比例不存 px，避免 DPI/resize 后错乱） */
  xRatio: number;
  /** 屏幕高度比例 0-1 */
  yRatio: number;
  /** 吸附侧：拖拽松手时判定，null = 不吸附 */
  snappedSide: "left" | "right" | null;
}

export interface AiHostState {
  /** feature flag：按 scene 控制新旧逻辑。Step 6 迁移完后删除 */
  featureFlags: Record<AiScene, boolean>;
  /** 面板开关 */
  panelOpen: boolean;
  /** 当前面板形态 */
  panelForm: PanelForm;
  /** orb 位置（只在 snapOrb 时持久化） */
  orb: OrbPosition;
  /** 当前激活 scene（宿主路由匹配后写入） */
  activeScene: AiScene;
  /** question 场景：当前激活的提示等级线程（0-3），驱动多线程隔离 */
  questionActiveLevel: number;
  /** question 场景：被前端"隐藏视图"的等级集合（仅前端隐藏，绝不删后端库） */
  questionClearedLevels: number[];
}

// ---- 默认值 ----

const DEFAULT_ORB_POSITION: OrbPosition = {
  // SSR 兜底；浏览器端会用 defaultOrbPosition() 按视口算出真实边距
  xRatio: 0.94,
  yRatio: 0.78,
  snappedSide: "right",
};

/** 墨师尺寸 & 默认边距：右侧贴壁 8px，底部留 56px 不贴底 */
const ORB_SIZE_PX = 118;
const ORB_EDGE_GAP_PX = 8;
const ORB_BOTTOM_GAP_PX = 56;

function defaultOrbPosition(): OrbPosition {
  if (typeof window === "undefined") return DEFAULT_ORB_POSITION;
  const vw = window.innerWidth;
  const vh = window.innerHeight;
  if (vw === 0 || vh === 0) return DEFAULT_ORB_POSITION;
  return {
    xRatio: Math.min(Math.max((vw - ORB_SIZE_PX / 2 - ORB_EDGE_GAP_PX) / vw, 0.05), 0.98),
    yRatio: Math.min(Math.max((vh - ORB_SIZE_PX / 2 - ORB_BOTTOM_GAP_PX) / vh, 0.08), 0.95),
    snappedSide: "right",
  };
}

const DEFAULT_FLAGS: Record<AiScene, boolean> = {
  home: true,
  questions: true,
  question: true,
  interview: false,
  generic: false,
};

const LOCAL_STORAGE_KEY = "moshi-orb-position-v2";

function loadOrbFromStorage(): OrbPosition {
  if (typeof window === "undefined") return DEFAULT_ORB_POSITION;
  try {
    const raw = window.localStorage.getItem(LOCAL_STORAGE_KEY);
    if (!raw) return defaultOrbPosition();
    const parsed = JSON.parse(raw) as OrbPosition;
    if (typeof parsed.xRatio === "number" && typeof parsed.yRatio === "number") {
      const safeX = Math.min(Math.max(parsed.xRatio, 0.05), 0.98);
      const safeY = Math.min(Math.max(parsed.yRatio, 0.08), 0.95);
      return {
        xRatio: safeX,
        yRatio: safeY,
        snappedSide: parsed.snappedSide ?? null,
      };
    }
  } catch {
    /* ignore */
  }
  return defaultOrbPosition();
}

function persistOrb(pos: OrbPosition) {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(LOCAL_STORAGE_KEY, JSON.stringify(pos));
  } catch {
    /* quota errors: ignore */
  }
}

// ---- Slice ----

export const aiHostSlice = createSlice({
  name: "aiHost",
  initialState: {
    featureFlags: DEFAULT_FLAGS,
    panelOpen: false,
    panelForm: "drawer" as PanelForm,
    orb: loadOrbFromStorage(),
    activeScene: "generic" as AiScene,
    questionActiveLevel: 0,
    questionClearedLevels: [] as number[],
  } as AiHostState,

  reducers: {
    // ---- Feature flag ----

    setFlag: (state, action: PayloadAction<{ scene: AiScene; enabled: boolean }>) => {
      state.featureFlags[action.payload.scene] = action.payload.enabled;
    },

    // ---- 面板 ----

    openPanel: (state, action: PayloadAction<PanelForm | undefined>) => {
      state.panelOpen = true;
      if (action.payload) state.panelForm = action.payload;
    },
    closePanel: (state) => {
      state.panelOpen = false;
    },
    setPanelForm: (state, action: PayloadAction<PanelForm>) => {
      state.panelForm = action.payload;
    },

    // ---- Scene ----

    setActiveScene: (state, action: PayloadAction<AiScene>) => {
      state.activeScene = action.payload;
    },

    // ---- Orb 位置 ----
    // 拖拽中：纯内存更新，不写 localStorage，避免每帧触发 IO

    /** 拖拽过程中调，纯内存 */
    setOrbPosition: (state, action: PayloadAction<Partial<OrbPosition>>) => {
      state.orb = { ...state.orb, ...action.payload };
    },

    /** 拖拽结束：最终落位 + 判定吸附侧 + 持久化。唯一写 localStorage 的入口 */
    snapOrb: (state, action: PayloadAction<OrbPosition>) => {
      state.orb = action.payload;
      persistOrb(action.payload);
    },

    // ---- Question 多线程（L0-L3 隔离）----

    /** 切换激活等级线程；切 Tab 自动恢复该等级的视图（从 cleared 移除） */
    setQuestionLevel: (state, action: PayloadAction<number>) => {
      const level = Math.min(3, Math.max(0, action.payload));
      state.questionActiveLevel = level;
      state.questionClearedLevels = state.questionClearedLevels.filter((l) => l !== level);
    },

    /** 仅前端隐藏当前等级视图（绝不删后端库） */
    clearQuestionLevel: (state, action: PayloadAction<number>) => {
      const level = action.payload;
      if (!state.questionClearedLevels.includes(level)) {
        state.questionClearedLevels.push(level);
      }
    },

    /** 仅前端隐藏全部等级视图（绝不删后端库） */
    clearAllQuestionLevels: (state) => {
      state.questionClearedLevels = [0, 1, 2, 3];
    },
  },
});

export const {
  setFlag,
  openPanel,
  closePanel,
  setPanelForm,
  setActiveScene,
  setOrbPosition,
  snapOrb,
  setQuestionLevel,
  clearQuestionLevel,
  clearAllQuestionLevels,
} = aiHostSlice.actions;

export default aiHostSlice.reducer;
