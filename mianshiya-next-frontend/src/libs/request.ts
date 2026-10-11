import axios, { AxiosRequestConfig } from "axios";

// 创建 Axios 实例
// 区分开发和生产环境
const DEV_BASE_URL = "http://localhost:8101";
const PROD_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8101";
// SSR 在 Node 进程里发请求，浏览器在用户机器上发请求，同一个地址满足不了两种位置：
// 容器部署时 SSR 用 compose 服务名（API_BASE_URL），浏览器用对外发布的地址（NEXT_PUBLIC_API_BASE_URL，构建时内联）
const SERVER_BASE_URL = process.env.API_BASE_URL || "http://localhost:8101";
const isBrowser = typeof window !== "undefined";

function resolveBaseUrl(): string {
  if (!isBrowser) {
    return SERVER_BASE_URL;
  }
  return process.env.NODE_ENV === "production" ? PROD_BASE_URL : DEV_BASE_URL;
}

/**
 * 浏览器侧的后端地址。
 * SSE 用的是 EventSource，不走 axios 实例，但必须用同一套地址解析 ——
 * 否则容器部署时浏览器会去连 compose 内部的服务名，只在服务端渲染时能用。
 */
export function resolveBrowserBaseUrl(): string {
  return process.env.NODE_ENV === "production" ? PROD_BASE_URL : DEV_BASE_URL;
}

const myAxios = axios.create({
  baseURL: resolveBaseUrl(),
  timeout: 10000,
  withCredentials: true,
});

// 创建请求拦截器
myAxios.interceptors.request.use(
  function (config) {
    // 请求执行前执行
    return config;
  },
  function (error) {
    // 处理请求错误
    return Promise.reject(error);
  },
);

// 创建响应拦截器
myAxios.interceptors.response.use(
  // 2xx 响应触发
  function (response) {
    // 处理响应数据
    const { data } = response;
    // 未登录
    if (data.code === 40100) {
      // 不是获取用户信息接口，或者不是登录页面，则跳转到登录页面
      if (
        typeof window !== "undefined" &&
        !response.request.responseURL.includes("user/get/login") &&
        !window.location.pathname.includes("/user/login")
      ) {
        window.location.href = `/user/login?redirect=${window.location.href}`;
      }
    } else if (data.code !== 0) {
      // 其他错误
      throw new Error(data.message ?? "服务器错误");
    }
    return data;
  },
  // 非 2xx 响应触发
  function (error) {
    // 处理响应错误
    return Promise.reject(error);
  },
);

/**
 * 统一请求入口。
 * 响应拦截器已经解包 AxiosResponse，因此这里显式返回业务响应类型，
 * 保证 OpenAPI 生成的调用方能正确推断 res.data。
 */
const request = <T>(url: string, config?: AxiosRequestConfig): Promise<T> => {
  return myAxios.request<T, T>({
    url,
    ...config,
  });
};

export default request;
