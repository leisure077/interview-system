/** 将 unknown 异常安全转换为可展示文案。 */
export const getErrorMessage = (error: unknown): string => {
  return error instanceof Error ? error.message : String(error);
};
