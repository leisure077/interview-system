// @ts-ignore
/* eslint-disable */
import request from '@/libs/request';

/** getPracticeCalendar GET /api/practice/calendar */
export async function getPracticeCalendarUsingGet(
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getPracticeCalendarUsingGETParams,
  options?: { [key: string]: any },
) {
  return request<API.BaseResponseUserPracticeCalendarVO_>('/api/practice/calendar', {
    method: 'GET',
    params: {
      ...params,
    },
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
  // 叠加生成的Param类型 (非body参数swagger默认没有生成对象)
  params: API.getQuestionPracticeStatusUsingGETParams,
  options?: { [key: string]: any },
) {
  return request<API.BaseResponseUserQuestionPracticeVO_>('/api/practice/question/status', {
    method: 'GET',
    params: {
      ...params,
    },
    ...(options || {}),
  });
}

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
export async function getPracticeStatsUsingGet(options?: { [key: string]: any }) {
  return request<API.BaseResponseUserPracticeStatsVO_>('/api/practice/stats', {
    method: 'GET',
    ...(options || {}),
  });
}
