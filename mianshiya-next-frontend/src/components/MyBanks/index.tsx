"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import {
  Button,
  Empty,
  Form,
  Input,
  List,
  Modal,
  Popconfirm,
  Typography,
  message,
} from "antd";
import { DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import {
  addQuestionBankUsingPost,
  deleteQuestionBankUsingPost,
  listMyQuestionBankVoByPageUsingPost,
} from "@/api/questionBankController";
import { getLoginUserUsingGet } from "@/api/userController";
import "./index.css";

const { Text } = Typography;

/**
 * 我的题库：登录用户在这里新建 / 删除自己的题库。
 * 后端仍有每人题库数量上限，超限时会返回明确错误。
 */
const MyBanks = () => {
  const [loggedIn, setLoggedIn] = useState<boolean>();
  const [banks, setBanks] = useState<API.QuestionBankVO[]>([]);
  const [loading, setLoading] = useState(false);
  const [open, setOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await listMyQuestionBankVoByPageUsingPost({
        current: 1,
        pageSize: 20,
      });
      setBanks(res.data?.records ?? []);
    } catch (e) {
      message.error((e as Error).message || "加载我的题库失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    getLoginUserUsingGet()
      .then((res) => {
        const ok = Boolean(res?.data?.id);
        setLoggedIn(ok);
        if (ok) {
          load();
        }
      })
      .catch(() => setLoggedIn(false));
  }, [load]);

  const create = async () => {
    const values = await form.validateFields();
    setSubmitting(true);
    try {
      const res = await addQuestionBankUsingPost({
        title: values.title?.trim(),
        description: values.description?.trim(),
      });
      if (res.code === 0) {
        message.success("题库已创建");
        setOpen(false);
        form.resetFields();
        load();
      }
    } catch (e) {
      message.error((e as Error).message || "创建失败");
    } finally {
      setSubmitting(false);
    }
  };

  const remove = async (id?: number) => {
    if (!id) {
      return;
    }
    try {
      await deleteQuestionBankUsingPost({ id });
      message.success("已删除");
      load();
    } catch (e) {
      message.error((e as Error).message || "删除失败");
    }
  };

  if (loggedIn === false) {
    return (
      <div className="my-banks-login">
        <Text type="secondary">登录后可以新建和管理自己的题库。</Text>
        <Link href="/user/login?redirect=/banks">
          <Button type="primary">去登录</Button>
        </Link>
      </div>
    );
  }

  return (
    <div className="my-banks">
      <div className="my-banks-head">
        <div>
          <Text strong>我的题库</Text>
          <Text type="secondary" className="my-banks-count">
            共 {banks.length} 个
          </Text>
        </div>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => setOpen(true)}>
          新建题库
        </Button>
      </div>

      <List
        loading={loading}
        dataSource={banks}
        locale={{ emptyText: <Empty description="还没有自己的题库，点右上角新建一个" /> }}
        renderItem={(bank) => (
          <List.Item
            actions={[
              <Link key="open" href={`/bank/${bank.id}`}>
                <Button type="link" size="small">
                  进入
                </Button>
              </Link>,
              <Popconfirm
                key="delete"
                title="删除后不可恢复，确认删除？"
                onConfirm={() => remove(bank.id)}
              >
                <Button type="link" size="small" danger icon={<DeleteOutlined />}>
                  删除
                </Button>
              </Popconfirm>,
            ]}
          >
            <List.Item.Meta
              title={<Link href={`/bank/${bank.id}`}>{bank.title || "未命名题库"}</Link>}
              description={
                <span className="my-banks-desc">
                  {bank.description || "暂无描述"}
                  {typeof bank.questionPage?.total === "number" ? (
                    <span className="my-banks-tag">{bank.questionPage.total} 题</span>
                  ) : null}
                </span>
              }
            />
          </List.Item>
        )}
      />

      <Modal
        title="新建题库"
        open={open}
        okText="创建"
        cancelText="取消"
        confirmLoading={submitting}
        onOk={create}
        onCancel={() => {
          setOpen(false);
          form.resetFields();
        }}
        destroyOnClose
      >
        <Form form={form} layout="vertical" preserve={false}>
          <Form.Item
            name="title"
            label="标题"
            rules={[
              { required: true, message: "请输入题库标题" },
              { max: 60, message: "标题最多 60 个字" },
            ]}
          >
            <Input placeholder="例如：我的错题本" maxLength={60} showCount />
          </Form.Item>
          <Form.Item
            name="description"
            label="描述（可选）"
            rules={[{ max: 1024, message: "描述最多 1024 个字" }]}
          >
            <Input.TextArea
              placeholder="这个题库准备放什么题？"
              rows={3}
              maxLength={1024}
              showCount
            />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

export default MyBanks;
