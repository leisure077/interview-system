import path from "node:path";
import { fileURLToPath } from "node:url";

const dirname = path.dirname(fileURLToPath(import.meta.url));

/** @type {import('next').NextConfig} */
const nextConfig = {
    output: "standalone",
    webpack: (config) => {
        // 精确匹配裸导入 '@ant-design/pro-utils'，换成 SSR 安全的 useBreakpoint 包装
        config.resolve.alias = {
            ...config.resolve.alias,
            "@ant-design/pro-utils$": path.join(
                dirname,
                "src/patches/proUtilsSsrSafe.ts"
            ),
        };
        return config;
    },
};

export default nextConfig;
