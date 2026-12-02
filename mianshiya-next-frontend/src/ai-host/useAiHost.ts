"use client";

import { useCallback, useEffect } from "react";
import { useDispatch, useSelector } from "react-redux";
import { RootState } from "@/stores";
import {
  AiScene,
  PanelForm,
  openPanel as openPanelAction,
  closePanel as closePanelAction,
  setPanelForm as setPanelFormAction,
  setActiveScene,
} from "@/stores/aiHost";
import { useRouteContext, RouteContext } from "@/ai-host/useRouteContext";

export interface UseAiHostReturn {
  route: RouteContext;
  activeScene: AiScene;
  isHostActive: boolean;
  panelOpen: boolean;
  panelForm: PanelForm;
  openAiPanel: (form?: PanelForm) => void;
  closeAiPanel: () => void;
  setAiPanelForm: (form: PanelForm) => void;
}

export function useAiHost(): UseAiHostReturn {
  const dispatch = useDispatch();
  const route = useRouteContext();

  const activeScene = useSelector((state: RootState) => state.aiHost.activeScene);
  const panelOpen = useSelector((state: RootState) => state.aiHost.panelOpen);
  const panelForm = useSelector((state: RootState) => state.aiHost.panelForm);
  const featureFlags = useSelector((state: RootState) => state.aiHost.featureFlags);

  useEffect(() => {
    const targetScene = featureFlags[route.scene] ? route.scene : "generic";
    if (targetScene !== activeScene) {
      dispatch(setActiveScene(targetScene));
    }
  }, [route.scene, featureFlags, activeScene, dispatch]);

  const isHostActive = featureFlags[route.scene];

  const openAiPanel = useCallback(
    (form?: PanelForm) => {
      dispatch(openPanelAction(form));
    },
    [dispatch],
  );

  const closeAiPanel = useCallback(() => {
    dispatch(closePanelAction());
  }, [dispatch]);

  const setAiPanelForm = useCallback(
    (form: PanelForm) => {
      dispatch(setPanelFormAction(form));
    },
    [dispatch],
  );

  return {
    route,
    activeScene,
    isHostActive,
    panelOpen,
    panelForm,
    openAiPanel,
    closeAiPanel,
    setAiPanelForm,
  };
}
