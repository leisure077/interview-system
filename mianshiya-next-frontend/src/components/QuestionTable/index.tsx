"use client";
import {
  getQuestionFiltersUsingGet,
  getQuestionTagsUsingGet,
  searchQuestionVoByPageUsingPost,
} from "@/api/questionController";
import type { ProColumns } from "@ant-design/pro-components";
import { ProTable } from "@ant-design/pro-components";
import React, { useEffect, useMemo, useRef, useState } from "react";
import TagList from "@/components/TagList";
import { Button, Input, Select, TablePaginationConfig } from "antd";
import Link from "next/link";
import "./index.css";

interface Props {
  // 默认值（用于展示服务端渲染的数据）
  defaultQuestionList?: API.QuestionVO[];
  defaultTotal?: number;
  // 默认搜索条件
  defaultSearchParams?: API.QuestionQueryRequest;
}

const PAGE_SIZE = 12;

/** 标签候选最多渲染多少个气泡（按后端频率降序取前 N，其余可直接输入） */
const MAX_TAG_OPTIONS = 300;

/**
 * 题目表格组件
 *
 * 搜索区为自定义 2×2 表单，表格数据由组件直接拉取（不依赖 ProTable 的 request），
 * 避免 ProTable 内建搜索/折叠与列设置耦合。
 *
 * @constructor
 */
const QuestionTable: React.FC<Props> = (props) => {
  const { defaultQuestionList, defaultTotal, defaultSearchParams = {} } = props;
  // 题目列表
  const [questionList, setQuestionList] = useState<API.QuestionVO[]>(
    defaultQuestionList || [],
  );
  // 题目总数
  const [total, setTotal] = useState<number>(defaultTotal || 0);
  // 分页 + 加载态
  const [pageInfo, setPageInfo] = useState({ current: 1, pageSize: PAGE_SIZE });
  const [loading, setLoading] = useState(false);
  // 做题类型 / 岗位选项（来自后端配置，前端不硬编码映射表）
  const [filterOptions, setFilterOptions] = useState<API.QuestionFilterVO>({});
  // 全部题目标签，供「标签」下拉直接勾选（仍支持手输新标签）
  const [tagOptions, setTagOptions] = useState<string[]>([]);

  // 只渲染高频标签气泡，避免 2000+ 个选项一次性铺开
  const tagSelectOptions = useMemo(
    () =>
      tagOptions
        .slice(0, MAX_TAG_OPTIONS)
        .map((tag) => ({ label: tag, value: tag })),
    [tagOptions],
  );

  // 检索条件（受控，便于 2×2 自定义搜索区）
  const initialKeyword = defaultSearchParams.searchText || defaultSearchParams.title || "";
  const [searchText, setSearchText] = useState<string>(initialKeyword);
  const [typeKeys, setTypeKeys] = useState<string[]>([]);
  const [jobKeys, setJobKeys] = useState<string[]>([]);
  const [tags, setTags] = useState<string[]>([]);

  // 当前生效的检索条件（自动筛选与点击查询共用）
  const queryRef = useRef<API.QuestionQueryRequest>({
    searchText: initialKeyword || undefined,
  });

  useEffect(() => {
    getQuestionFiltersUsingGet()
      .then((res) => setFilterOptions(res.data || {}))
      .catch(() => setFilterOptions({}));
    getQuestionTagsUsingGet()
      .then((res) => setTagOptions(res.data || []))
      .catch(() => setTagOptions([]));
  }, []);

  /**
   * 拉取数据：page 变化（翻页/重新查询）时直接请求接口
   */
  const loadData = async (
    page: number,
    pageSize: number,
    query: API.QuestionQueryRequest,
  ) => {
    setLoading(true);
    try {
      const { data, code } = await searchQuestionVoByPageUsingPost({
        ...query,
        current: page,
        pageSize,
        sortField: "createTime",
        sortOrder: "descend",
      });
      if (code === 0) {
        setQuestionList(data?.records || []);
        setTotal(data?.total || 0);
        setPageInfo({ current: page, pageSize });
      }
    } finally {
      setLoading(false);
    }
  };

  const applyFilters = (next: {
    searchText?: string;
    typeKeys?: string[];
    jobKeys?: string[];
    tags?: string[];
  }) => {
    const query: API.QuestionQueryRequest = {
      searchText: next.searchText?.trim() || undefined,
      typeKeys: next.typeKeys && next.typeKeys.length > 0 ? next.typeKeys : undefined,
      jobKeys: next.jobKeys && next.jobKeys.length > 0 ? next.jobKeys : undefined,
      tags: next.tags && next.tags.length > 0 ? next.tags : undefined,
    };
    queryRef.current = query;
    loadData(1, pageInfo.pageSize, query);
  };

  const doSearch = () => applyFilters({ searchText, typeKeys, jobKeys, tags });

  const doReset = () => {
    setSearchText("");
    setTypeKeys([]);
    setJobKeys([]);
    setTags([]);
    queryRef.current = {};
    loadData(1, pageInfo.pageSize, {});
  };

  /**
   * 表格列配置（搜索区已改为自定义 2×2 表单，这里只保留展示列）
   */
  const columns: ProColumns<API.QuestionVO>[] = [
    {
      title: "标题",
      dataIndex: "title",
      valueType: "text",
      // 标题是表格的必备列：从列设置里移除，保证用户无法取消勾选导致空表
      disable: true,
      render: (_, record) => {
        return <Link href={`/question/${record.id}`}>{record.title}</Link>;
      },
    },
    {
      title: "标签",
      dataIndex: "tags",
      valueType: "select",
      render: (_, record) => {
        return <TagList tagList={record.tagList} />;
      },
    },
  ];

  return (
    <div className="question-table">
      <div className="question-filter">
        <div className="question-filter-grid">
          <div className="question-field">
            <span className="question-field-label">搜索</span>
            <Input
              allowClear
              placeholder="请输入题目标题关键词"
              value={searchText}
              onChange={(e) => setSearchText(e.target.value)}
              onPressEnter={doSearch}
            />
          </div>
          <div className="question-field">
            <span className="question-field-label">题型</span>
            <Select
              mode="multiple"
              allowClear
              virtual={false}
              maxTagCount="responsive"
              className="question-multi-select"
              popupClassName="question-filter-popup"
              placeholder="可多选，如算法题、八股文"
              value={typeKeys}
              onChange={(value: string[]) => {
                setTypeKeys(value);
                // 选择即筛选，减少一次「查询」点击
                applyFilters({ searchText, typeKeys: value, jobKeys, tags });
              }}
              options={(filterOptions.types || []).map((item) => ({
                label: item.label,
                value: item.key,
              }))}
            />
          </div>
          <div className="question-field">
            <span className="question-field-label">岗位</span>
            <Select
              mode="multiple"
              allowClear
              virtual={false}
              maxTagCount="responsive"
              className="question-multi-select"
              popupClassName="question-filter-popup"
              placeholder="可多选，如 Java 后端、测试"
              value={jobKeys}
              onChange={(value: string[]) => {
                setJobKeys(value);
                applyFilters({ searchText, typeKeys, jobKeys: value, tags });
              }}
              options={(filterOptions.jobs || []).map((item) => ({
                label: item.label,
                value: item.key,
              }))}
            />
          </div>
          <div className="question-field question-field-actions">
            <span className="question-field-label">标签</span>
            <Select
              mode="tags"
              allowClear
              virtual={false}
              listHeight={320}
              maxTagCount="responsive"
              className="question-multi-select"
              popupClassName="question-filter-popup"
              placeholder="可多选或输入，如 Java、并发"
              value={tags}
              onChange={(value) => {
                setTags(value);
                applyFilters({ searchText, typeKeys, jobKeys, tags: value });
              }}
              tokenSeparators={[",", "，"]}
              options={tagSelectOptions}
            />
            <Button onClick={doReset}>重置</Button>
            <Button type="primary" onClick={doSearch}>
              查询
            </Button>
          </div>
        </div>
      </div>

      <ProTable<API.QuestionVO>
        size="large"
        search={false}
        loading={loading}
        // 记住用户的列展示偏好；标题列已 disable，重置后至少保留标题与标签
        columnsState={{
          persistenceKey: "questions-table-columns-v2",
          persistenceType: "localStorage",
          defaultValue: {
            title: { show: true },
            tags: { show: true },
          },
        }}
        dataSource={questionList}
        pagination={
          {
            current: pageInfo.current,
            pageSize: pageInfo.pageSize,
            showTotal: (count) => `总共 ${count} 条`,
            showSizeChanger: false,
            total,
            onChange: (page, pageSize) => {
              loadData(page, pageSize || pageInfo.pageSize, queryRef.current);
            },
          } as TablePaginationConfig
        }
        columns={columns}
      />
    </div>
  );
};
export default QuestionTable;
