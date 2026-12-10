import {
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import type { ActionType, ProColumns } from '@ant-design/pro-components';
import {
  ModalForm,
  PageContainer,
  ProFormSelect,
  ProFormText,
  ProFormTextArea,
  ProTable,
} from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import { Access, history, useAccess } from '@umijs/max';
import { Alert, Button, message, Popconfirm, Space, Tag } from 'antd';
import { useRef } from 'react';
import { PERMISSION } from '@/access/permissionCodes';
import {
  addTicket,
  getPermissionProfile,
  listTickets,
  removeTicket,
  updateTicket,
} from '@/services/demo/tickets';

/**
 * 权限示例 · 工单列表。
 *
 * 这一页同时演示三个层级：
 * 1. **菜单**：进得来这一页，说明角色有菜单码（见 `access/permissionCodes.ts`）；
 *    否则侧边栏里没有它，直接敲 URL 会被路由级 access 挡到 403。
 * 2. **按钮**：新建 / 编辑 / 删除分别受三个按钮码控制，没有就置灰并给出提示。
 * 3. **数据**：列表条数已经被 `@DataPerm` 收窄过 —— 页面不参与这个判断，
 *    顶部提示条只是把「后端解析出来的范围」显示出来，方便对照。
 *
 * 接口权限不在这里判断：点下去有没有权限，由后端 403 说话。
 */

const STATUS_ENUM: Record<number, { text: string; color: string }> = {
  1: { text: '待处理', color: 'orange' },
  2: { text: '处理中', color: 'blue' },
  3: { text: '已完成', color: 'green' },
};

/** 数据范围的展示文案 */
const SCOPE_LABEL: Record<string, string> = {
  SELF: '仅本人',
  DEPT: '本部门',
  TOP_DEPT: '顶级部门',
  SUBSIDIARY: '本子公司',
  COMPANY: '本公司',
};

const scopeText = (scope?: Demo.DataScope | null): string => {
  if (!scope) {
    // 解析结果是 null 时的语义是「没配 → 不过滤」，不是「什么都能看」
    return '未配置数据权限（不过滤，等同于能看全部）';
  }
  const label = SCOPE_LABEL[scope.level] ?? scope.level;
  if (scope.level === 'SELF') {
    return `${label}（create_by = ${scope.userId ?? '-'}）`;
  }
  return `${label}（dept_id ∈ [${scope.deptIds.join(', ') || '空'}]）`;
};

const TicketList: React.FC = () => {
  const actionRef = useRef<ActionType | null>(null);
  const access = useAccess();
  const [messageApi, contextHolder] = message.useMessage();

  // 数据范围提示 —— 只是「后端刚才是怎么解析的」的可视化，不参与任何判断
  const { data: profile } = useQuery({
    queryKey: ['demo', 'permission-profile'],
    queryFn: async () => (await getPermissionProfile()).data,
  });

  const columns: ProColumns<Demo.Ticket>[] = [
    {
      title: '标题',
      dataIndex: 'title',
      // 后端参数名是 keyword，在 request 里映射一次
    },
    {
      title: '状态',
      dataIndex: 'status',
      valueType: 'select',
      valueEnum: {
        1: { text: '待处理' },
        2: { text: '处理中' },
        3: { text: '已完成' },
      },
      render: (_, record) => {
        const item = STATUS_ENUM[record.status] ?? {
          text: record.status,
          color: 'default',
        };
        return <Tag color={item.color}>{item.text}</Tag>;
      },
    },
    {
      title: '归属部门',
      dataIndex: 'deptId',
      search: false,
      // 数据权限按它过滤，所以显示出来便于对照「为什么这条我看得见」
      render: (_, record) => record.deptId ?? '-',
    },
    {
      title: '创建人',
      dataIndex: 'createBy',
      search: false,
      render: (_, record) => record.createBy ?? '-',
    },
    {
      title: '创建时间',
      dataIndex: 'createTime',
      valueType: 'dateTime',
      search: false,
    },
    {
      title: '操作',
      valueType: 'option',
      width: 160,
      render: (_, record) => [
        <ModalForm
          key="edit"
          title="编辑工单"
          trigger={
            <Button
              type="link"
              size="small"
              disabled={!access.canUpdateDemoTicket}
            >
              编辑
            </Button>
          }
          initialValues={record}
          modalProps={{ destroyOnHidden: true }}
          onFinish={async (values) => {
            await updateTicket(record.id, values as Demo.TicketSaveParams);
            messageApi.success('已保存');
            actionRef.current?.reload();
            return true;
          }}
        >
          <ProFormText name="title" label="标题" rules={[{ required: true }]} />
          <ProFormTextArea name="content" label="内容" />
          <ProFormSelect
            name="status"
            label="状态"
            options={[
              { label: '待处理', value: 1 },
              { label: '处理中', value: 2 },
              { label: '已完成', value: 3 },
            ]}
          />
        </ModalForm>,
        <Popconfirm
          key="delete"
          title="确认删除这条工单？"
          disabled={!access.canDeleteDemoTicket}
          onConfirm={async () => {
            await removeTicket(record.id);
            messageApi.success('已删除');
            actionRef.current?.reload();
          }}
        >
          <Button
            type="link"
            size="small"
            danger
            disabled={!access.canDeleteDemoTicket}
          >
            删除
          </Button>
        </Popconfirm>,
      ],
    },
  ];

  return (
    <PageContainer
      subTitle="菜单 / 按钮 / 接口 / 数据四类权限的分工示例"
      extra={
        <Space>
          <Button
            icon={<SafetyCertificateOutlined />}
            onClick={() => history.push('/demo/guard')}
          >
            权限自检
          </Button>
          <Button
            icon={<ReloadOutlined />}
            onClick={() => {
              actionRef.current?.reload();
            }}
          >
            刷新
          </Button>
        </Space>
      }
    >
      {contextHolder}

      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message={`当前数据范围：${scopeText(profile?.dataScope)}`}
        description={
          <span>
            这一行来自 <code>GET /demo/permission-profile</code>
            ，和列表用的是同一个权限码
            <code>{PERMISSION.dataTicketList}</code>。范围由「角色 →
            data_scope」决定， 见 sys-server 的「岗位-角色」配置。
          </span>
        }
      />

      <ProTable<Demo.Ticket>
        rowKey="id"
        actionRef={actionRef}
        columns={columns}
        search={{ labelWidth: 'auto' }}
        pagination={{ defaultPageSize: 10 }}
        request={async (params) => {
          const res = await listTickets({
            keyword: params.title,
            status: params.status,
            page: params.current,
            size: params.pageSize,
          });
          return {
            data: res.data?.list ?? [],
            total: res.data?.total ?? 0,
            success: true,
          };
        }}
        toolBarRender={() => [
          <Access
            key="create"
            accessible={!!access.canCreateDemoTicket}
            fallback={
              <Button type="primary" icon={<PlusOutlined />} disabled>
                新建（无 {PERMISSION.buttonTicketCreate} 权限）
              </Button>
            }
          >
            <ModalForm
              title="新建工单"
              trigger={
                <Button type="primary" icon={<PlusOutlined />}>
                  新建
                </Button>
              }
              modalProps={{ destroyOnHidden: true }}
              initialValues={{ status: 1 }}
              onFinish={async (values) => {
                await addTicket(values as Demo.TicketSaveParams);
                messageApi.success('已创建');
                actionRef.current?.reload();
                return true;
              }}
            >
              <ProFormText
                name="title"
                label="标题"
                rules={[{ required: true }]}
              />
              <ProFormTextArea name="content" label="内容" />
              <ProFormSelect
                name="status"
                label="状态"
                options={[
                  { label: '待处理', value: 1 },
                  { label: '处理中', value: 2 },
                  { label: '已完成', value: 3 },
                ]}
              />
            </ModalForm>
          </Access>,
        ]}
      />
    </PageContainer>
  );
};

export default TicketList;
