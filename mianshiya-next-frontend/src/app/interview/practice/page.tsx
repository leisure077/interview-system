import { Suspense } from "react";
import PracticeRoom from "@/components/PracticeRoom";

export const dynamic = "force-dynamic";

/**
 * 专项练习页：独立 AI 面试官会话。
 * useSearchParams 需要 Suspense 边界，这里由服务端页面提供。
 */
export default function InterviewPracticePage() {
  return (
    <Suspense fallback={<div style={{ padding: 64, textAlign: "center" }}>正在加载专项练习…</div>}>
      <PracticeRoom />
    </Suspense>
  );
}
