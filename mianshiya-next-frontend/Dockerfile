# 前端镜像：Next.js 14 standalone 输出，构建上下文是 mianshiya-next-frontend 目录。
#
#   docker build -t mianshiya-frontend .
#
# 注意 NEXT_PUBLIC_API_BASE_URL 是「构建时内联」进浏览器包的，改它必须重新 build 镜像，
# 运行时传 -e 是不生效的；SSR 侧的 API_BASE_URL 反过来只在运行时读，可以 -e 注入。

ARG BASE_IMAGE=docker.m.daocloud.io/library/node:20-alpine

# ---------- 依赖层：只改业务代码时这一层命中缓存 ----------
FROM ${BASE_IMAGE} AS deps
ARG NPM_REGISTRY=https://registry.npmmirror.com
WORKDIR /app
# .npmrc 里有 legacy-peer-deps，必须在 npm ci 之前就位，否则依赖树解析不过去
COPY package.json package-lock.json .npmrc ./
RUN npm ci --registry=${NPM_REGISTRY}

# ---------- 构建层 ----------
FROM ${BASE_IMAGE} AS builder
ARG NEXT_PUBLIC_API_BASE_URL=http://localhost:8101
ENV NEXT_PUBLIC_API_BASE_URL=${NEXT_PUBLIC_API_BASE_URL}
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

# ---------- 运行层 ----------
FROM ${BASE_IMAGE} AS runner
WORKDIR /app
ENV NODE_ENV=production \
    PORT=3000 \
    HOSTNAME=0.0.0.0
# standalone 产物只含 server.js + 被依赖到的文件，比整份 .next 小一个量级
COPY --from=builder /app/.next/standalone ./
COPY --from=builder /app/.next/static ./.next/static
COPY --from=builder /app/public ./public

# node 镜像自带的非 root 用户
USER node
EXPOSE 3000

# busybox 的 wget 就够用：首页 200 说明 Next 已接管 SSR
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=6 \
    CMD wget -q --spider http://127.0.0.1:3000/ || exit 1

CMD ["node", "server.js"]
