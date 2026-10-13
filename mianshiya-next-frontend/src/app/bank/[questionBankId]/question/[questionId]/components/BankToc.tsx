"use client";
import { Menu, Select, Typography } from "antd";
import Sider from "antd/es/layout/Sider";
import Title from "antd/es/typography/Title";
import { useRouter } from "next/navigation";

export interface BankTocItem {
  id: string;
  title: string;
}

interface Props {
  bankId: number;
  bankTitle: string;
  items: BankTocItem[];
  selectedId: string;
}

/**
 * 题库题目目录：宽屏侧边栏、中屏收窄、窄屏回缩为顶部下拉，保证题目第一时间可见。
 * 展示形态完全由 CSS 媒体查询控制，这里两种都渲染，避免断点判断的 SSR 水合不一致。
 */
export default function BankToc({ bankId, bankTitle, items, selectedId }: Props) {
  const router = useRouter();
  const go = (id: string) => router.push(`/bank/${bankId}/question/${id}`);
  const options = items.map((q) => ({ value: q.id, label: q.title }));

  return (
    <>
      <Sider width={240} theme="light" className="bank-toc-sider">
        <Title level={4} className="bank-toc-title">
          {bankTitle}
        </Title>
        <Menu
          className="bank-toc-menu"
          items={options.map((o) => ({ key: o.value, label: o.label }))}
          selectedKeys={[selectedId]}
          onClick={({ key }) => go(key)}
        />
      </Sider>
      <div className="bank-toc-compact">
        <Typography.Text strong className="bank-toc-compact-title">
          {bankTitle}
        </Typography.Text>
        <Select
          value={selectedId}
          onChange={go}
          options={options}
          showSearch
          optionFilterProp="label"
          style={{ width: "100%" }}
          size="large"
          popupMatchSelectWidth={false}
          listHeight={360}
        />
      </div>
    </>
  );
}
