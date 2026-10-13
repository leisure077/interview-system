// 替换 @ant-design/pro-utils 的 useBreakpoint：原实现把 window.matchMedia 的读取放在
// useState 初始值里，SSR 得到 undefined、客户端首帧得到 'xs'/'lg'，与 ProLayout 的
// screen-* 类名和 GlobalHeader 汉堡菜单一起造成水合不匹配。
// useSyncExternalStore 在水合阶段固定用服务端快照，水合完成后才切到真实断点。
// 断点表与 pro-utils/es/useMediaQuery/index.js 的 MediaQueryEnum 保持一致。
import { useSyncExternalStore } from "react";

export * from "@ant-design/pro-utils/es";

const MediaQueryEnum: Record<string, string> = {
  xs: "(max-width: 575px)",
  sm: "(min-width: 576px) and (max-width: 767px)",
  md: "(min-width: 768px) and (max-width: 991px)",
  lg: "(min-width: 992px) and (max-width: 1199px)",
  xl: "(min-width: 1200px) and (max-width: 1599px)",
  xxl: "(min-width: 1600px)",
};

function getScreenClassName(): string | undefined {
  if (typeof window === "undefined") {
    return undefined;
  }
  return Object.keys(MediaQueryEnum).find((key) =>
    window.matchMedia(MediaQueryEnum[key]).matches
  );
}

function subscribe(callback: () => void) {
  const queries = Object.values(MediaQueryEnum).map((query) =>
    window.matchMedia(query)
  );
  queries.forEach((query) => query.addEventListener("change", callback));
  return () =>
    queries.forEach((query) => query.removeEventListener("change", callback));
}

export function useBreakpoint(): string | undefined {
  return useSyncExternalStore(subscribe, getScreenClassName, () => undefined);
}
