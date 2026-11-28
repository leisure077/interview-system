/**
 * 展示层清洗：模型偶尔会回显内部提示里的围栏标签（<untrusted ...>），
 * 这些标记只用于提示词隔离，绝不能出现在用户界面上。
 */
export function stripPromptFence(text: string): string {
  if (!text) {
    return "";
  }
  const cleaned = text
    .replace(/<\/?untrusted\b[^>]*>/gi, "")
    // 模型回显题干数据块时带的内部字段行（标题 / 标签）对用户没有意义，直接隐藏
    .replace(/^\s*(标题|标签)\s*[:：].*$/gm, "")
    .replace(/^\s*题目\s*[:：]\s*/gm, "**题目：** ")
    // 模型有时会把同一行题目重复输出两遍，去掉相邻完全重复的行
    .split("\n")
    .filter((line, index, arr) => {
      const trimmed = line.trim();
      if (!trimmed) {
        return true;
      }
      let prev = index - 1;
      while (prev >= 0 && !arr[prev].trim()) {
        prev -= 1;
      }
      return prev < 0 || arr[prev].trim() !== trimmed;
    })
    .join("\n")
    .replace(/\n{3,}/g, "\n\n");
  return cleaned.trim();
}
