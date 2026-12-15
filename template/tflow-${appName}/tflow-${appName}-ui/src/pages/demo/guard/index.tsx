import { PageContainer, ProCard } from '@ant-design/pro-components';
import { useQuery } from '@tanstack/react-query';
import { useAccess, useModel } from '@umijs/max';
import {
  Alert,
  Button,
  Descriptions,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useState } from 'react';
import {
  API_CODES,
  BTN_CODES,
  DATA_CODES,
  MENU_CODES,
  PERMISSION,
} from '@/access/permissionCodes';
import {
  getPermissionProfile,
  getTicket,
  listTickets,
  removeTicket,
  updateTicket,
} from '@/services/demo/tickets';

/**
 * 权限示例 · 接口权限自检。
 *
 * 这一页做两件事：
 * 1. 把「本地认为的权限」摊开：登录时 `POST /permissions/check` 返回的 map，
 *    和菜单 / 按钮 / 接口 / 数据四类码对照着看。
 * 2. 给每个接口一个「探测」按钮，用 `skipErrorHandler` 把真实的
 *    HTTP 403 / 业务错误都抓出来显示 —— 因为接口权限只有后端说了算。
 *
 * 注意：本地 map 是「上一次登录时」的快照，改了授权要重新登录才会变；
 * 而探测结果永远是实时的。两者的差异本身就是一个知识点。
 */

type ProbeResult = {
  name: string;
  ok: boolean;
  detail: string;
};

/** 把 umi request 抛出来的两种错误统一成一行文案 */
const describeError = (error: any): string => {
  const status = error?.response?.status;
  if (status) {
    const code = error.response?.data?.errorCode;
    const msg = error.response?.data?.errorMessage;
    return `HTTP ${status}${code ? ` · ${code}` : ''}${msg ? ` · ${msg}` : ''}`;
  }
  const info = error?.info;
  if (info) {
    // 业务错误：HTTP 200 + success=false
    return `业务错误 · ${info.errorCode ?? 'UNKNOWN'}${info.errorMessage ? ` · ${info.errorMessage}` : ''}`;
  }
  return error?.message ?? '未知错误';
};

const PermissionGuard: React.FC = () => {
  const access = useAccess();
  // permissionMap 就在 initialState 里，直接取来对照
  const { initialState } = useModel('@@initialState');
  const permissionMap = initialState?.permissionMap ?? {};

  const { data: profile, refetch: refetchProfile } = useQuery({
    queryKey: ['demo', 'permission-profile'],
    queryFn: async () => (await getPermissionProfile()).data,
  });

  const [results, setResults] = useState<ProbeResult[]>([]);
  const [probing, setProbing] = useState(false);

  /**
   * 探测一个接口：`skipErrorHandler` 让 umi 的全局错误处理（403 跳错误页）
   * 让位给这里，我们自己把状态码展示出来。
   */
  const probe = async (name: string, call: () => Promise<unknown>) => {
    setProbing(true);
    let result: ProbeResult;
    try {
      await call();
      result = { name, ok: true, detail: '调用成功（有接口权限）' };
    } catch (error) {
      result = { name, ok: false, detail: describeError(error) };
    }
    setResults((prev) => [result, ...prev].slice(0, 10));
    setProbing(false);
  };

  const probeAll = async () => {
    // 故意用 -1 这个不存在的 id：有权限时拿到业务错误，没权限时拿到 403，
    // 两种情况都不会真的改动数据
    const body = { title: '权限探测', status: 1 };
    await probe('GET  /demo/tickets', () =>
      listTickets(undefined, { skipErrorHandler: true }),
    );
    await probe('GET  /demo/tickets/-1', () =>
      getTicket(-1, { skipErrorHandler: true }),
    );
    await probe('PUT  /demo/tickets/-1', () =>
      updateTicket(-1, body, { skipErrorHandler: true }),
    );
    await probe('DEL  /demo/tickets/-1', () =>
      removeTicket(-1, { skipErrorHandler: true }),
    );
  };

  const permissionRows = [
    ...MENU_CODES.map((code) => ({
      code,
      type: '菜单',
      consumer: 'sys-server 组装菜单树',
    })),
    ...BTN_CODES.map((code) => ({
      code,
      type: '按钮',
      consumer: '前端 useAccess()',
    })),
    ...API_CODES.map((code) => ({
      code,
      type: '接口',
      consumer: '后端 @PreAuthorize',
    })),
    ...DATA_CODES.map((code) => ({
      code,
      type: '数据',
      consumer: '后端 @DataPerm',
    })),
  ].map((row) => ({ ...row, owned: !!permissionMap[row.code] }));

  const scope = profile?.dataScope;

  return (
    <PageContainer subTitle="接口权限只有后端说了算，这里把两边的判断摊开对照">
      <ProCard title="我是谁" style={{ marginBottom: 16 }}>
        <Descriptions column={3} size="small">
          <Descriptions.Item label="用户">
            {profile?.username ?? '-'}（id={profile?.userId ?? '-'}）
          </Descriptions.Item>
          <Descriptions.Item label="租户">
            {profile?.tenantId ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label="当前岗位">
            {profile?.currentPostId ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label="公司 / 子公司">
            {profile?.companyId ?? '-'} / {profile?.subsidiaryId ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label="顶级部门 / 部门">
            {profile?.topDeptId ?? '-'} / {profile?.deptId ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label="数据范围">
            {scope ? (
              <Tag color="blue">
                {scope.level}
                {scope.level === 'SELF'
                  ? ` · userId=${scope.userId ?? '-'}`
                  : ` · deptIds=[${scope.deptIds.join(', ') || '空'}]`}
              </Tag>
            ) : (
              <Tag color="default">未配置（不过滤）</Tag>
            )}
          </Descriptions.Item>
          <Descriptions.Item label="岗位角色" span={3}>
            {(profile?.postRoleCodes ?? []).join(' , ') || '-'}
          </Descriptions.Item>
          <Descriptions.Item label="额外角色" span={3}>
            {(profile?.userRoleCodes ?? []).join(' , ') || '-'}
          </Descriptions.Item>
        </Descriptions>
      </ProCard>

      <ProCard
        title="权限码对照"
        extra={
          <Typography.Text type="secondary">
            本地值来自登录时的批量校验，改授权后要重新登录才刷新
          </Typography.Text>
        }
        style={{ marginBottom: 16 }}
      >
        <Table
          rowKey="code"
          size="small"
          pagination={false}
          dataSource={permissionRows}
          columns={[
            { title: '权限码', dataIndex: 'code' },
            {
              title: '类型',
              dataIndex: 'type',
              width: 90,
              render: (type: string) => {
                const color =
                  type === '菜单'
                    ? 'purple'
                    : type === '按钮'
                      ? 'geekblue'
                      : type === '接口'
                        ? 'volcano'
                        : 'cyan';
                return <Tag color={color}>{type}</Tag>;
              },
            },
            { title: '谁来判断', dataIndex: 'consumer' },
            {
              title: '本地看到的',
              dataIndex: 'owned',
              width: 120,
              render: (owned: boolean) =>
                owned ? (
                  <Tag color="success">有</Tag>
                ) : (
                  <Tag color="error">无</Tag>
                ),
            },
          ]}
        />
      </ProCard>

      <ProCard
        title="接口探测"
        extra={
          <Space>
            <Button onClick={() => refetchProfile()}>刷新身份</Button>
            <Button type="primary" loading={probing} onClick={probeAll}>
              开始探测
            </Button>
          </Space>
        }
      >
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 12 }}
          message="探测用的是 id = -1（不存在的数据）：有权限时只会拿到业务错误，没权限时是 403，两种情况都不会改到真实数据"
          description={
            <span>
              想看 403：把角色上的
              <Typography.Text code>{PERMISSION.apiTicketList}</Typography.Text>
              去掉再点一次。注意「新建」按钮受的是
              <Typography.Text code>
                {PERMISSION.buttonTicketCreate}
              </Typography.Text>
              控制，和接口码是两条线 —— 只去掉接口码时按钮还在，点下去才 403。
            </span>
          }
        />
        <Table
          rowKey={(row, index) => `${row.name}-${index}`}
          size="small"
          pagination={false}
          locale={{ emptyText: '点上面的「探测全部接口」' }}
          dataSource={results}
          columns={[
            { title: '接口', dataIndex: 'name', width: 240 },
            {
              title: '结果',
              dataIndex: 'ok',
              width: 90,
              render: (ok: boolean) =>
                ok ? (
                  <Tag color="success">通过</Tag>
                ) : (
                  <Tag color="error">拒绝</Tag>
                ),
            },
            { title: '详情', dataIndex: 'detail' },
          ]}
        />

        <Alert
          style={{ marginTop: 12 }}
          type="warning"
          showIcon
          message="按钮权限（本地）与接口权限（后端）"
          description={
            <Space direction="vertical" size={2}>
              <span>
                新建按钮：{access.canCreateDemoTicket ? '显示' : '隐藏'} ｜
                编辑按钮：{access.canUpdateDemoTicket ? '显示' : '隐藏'} ｜
                删除按钮：{access.canDeleteDemoTicket ? '显示' : '隐藏'}
              </span>
              <span>
                这里显示「隐藏」时，按钮只是不渲染；接口有没有被拦住，
                看上面探测结果里的 403 —— 那才是真正的闸门。
              </span>
            </Space>
          }
        />
      </ProCard>
    </PageContainer>
  );
};

export default PermissionGuard;
