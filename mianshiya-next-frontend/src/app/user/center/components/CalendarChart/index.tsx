import React, { useEffect, useState } from "react";
import ReactECharts from "echarts-for-react";
import dayjs from "dayjs";
import { message } from "antd";
import { getPracticeCalendarUsingGet } from "@/api/userQuestionPracticeController";
import { getErrorMessage } from "@/utils/error";
import "./index.css";

interface Props {}

/**
 * 刷题日历图
 * @param props
 * @constructor
 */
const CalendarChart = (props: Props) => {
  const {} = props;

  // 年度刷题日历（打卡日期为一年中的第几天，从 1 开始）
  const [calendar, setCalendar] = useState<API.UserPracticeCalendarVO>({});
  // 当前年份
  const year = new Date().getFullYear();

  // 请求后端获取数据
  const fetchDataList = async () => {
    try {
      const res = await getPracticeCalendarUsingGet({ year });
      setCalendar(res.data ?? {});
    } catch (e) {
      message.error("获取刷题日历失败，" + getErrorMessage(e));
    }
  };

  // 保证只会调用一次
  useEffect(() => {
    fetchDataList();
  }, []);

  // 计算图表所需的数据
  const optionsData = (calendar.days ?? []).map((dayOfYear) => {
    // 计算日期字符串
    const dateStr = dayjs(`${year}-01-01`)
      .add(dayOfYear - 1, "day")
      .format("YYYY-MM-DD");
    return [dateStr, 1];
  });

  // 图表配置
  const options = {
    tooltip: {
      formatter: (params: { value: [string, number] }) => `${params.value[0]} 有刷题记录`,
    },
    visualMap: {
      show: false,
      min: 0,
      max: 1,
      inRange: {
        // 颜色从灰色到浅绿色
        color: ["#efefef", "lightgreen"],
      },
    },
    calendar: {
      range: year,
      left: 20,
      // 单元格自动宽度，高度为 16 像素
      cellSize: ["auto", 16],
      yearLabel: {
        position: "top",
        formatter: `${year} 年刷题记录${
          calendar.currentStreak ? ` · 已连续刷题 ${calendar.currentStreak} 天` : ""
        }`,
      },
    },
    series: {
      type: "heatmap",
      coordinateSystem: "calendar",
      data: optionsData,
    },
  };

  return <ReactECharts className="calendar-chart" option={options} />;
};

export default CalendarChart;
