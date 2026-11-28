import path from "node:path";
import { fileURLToPath } from "node:url";

const dirname = path.dirname(fileURLToPath(import.meta.url));

/** @type {import('next').NextConfig} */
const nextConfig = {
    output: "standalone",
    // 按需编译大包：antd / 图标 / 图表库整包参与编译会让 dev 首次加载很慢、点链接迟迟不跳转
    experimental: {
        optimizePackageImports: [
            "antd",
            "@ant-design/icons",
            "@ant-design/pro-components",
            "@ant-design/pro-table",
            "echarts",
            "echarts-for-react",
        ],
    },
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
