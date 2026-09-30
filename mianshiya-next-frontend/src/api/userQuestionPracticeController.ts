// @ts-ignore
/* eslint-disable */
import request from '@/libs/request';

/** recordPractice POST /api/practice/record */
export async function recordPracticeUsingPost(
  body: API.UserQuestionPracticeRecordRequest,
  options?: { [key: string]: any },
) {
  return request<API.BaseResponseBoolean_>('/api/practice/record', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  });
}

/** getPracticeStats GET /api/practice/stats */
export async function getPracticeStatsUsingGet(
  options?: { [key: string]: any },
) {
  return request<API.BaseResponseUserPracticeStatsVO_>('/api/practice/stats', {
    method: 'GET',
    ...(options || {}),
  });
}

/** listPracticeByPage POST /api/practice/list/page */
export async function listPracticeByPageUsingPost(
  body: API.UserQuestionPracticeQueryRequest,
  options?: { [key: string]: any },
) {
  return request<API.BaseResponsePageUserQuestionPracticeVO_>('/api/practice/list/page', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    data: body,
    ...(options || {}),
  });
}

/** getQuestionPracticeStatus GET /api/practice/question/status */
export async function getQuestionPracticeStatusUsingGet(
  params: { questionId: number },
  options?: { [key: string]: any },
) {
  return request<API.BaseResponseUserQuestionPracticeVO_>('/api/practice/question/status', {
    method: 'GET',
    params,
    ...(options || {}),
  });
}
