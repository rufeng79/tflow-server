import { describe, expect, it } from 'vitest';
import access from './access';
import { PERMISSION } from './access/permissionCodes';

/**
 * access 工厂只做一件事：把后端返回的 `{code → boolean}` 翻译成
 * `useAccess()` 可读的字段。所以这里只测「映射对不对」，
 * 不测权限本身（那是后端 @PreAuthorize 的事）。
 */
describe('access', () => {
  it('permissionMap 为空时全部为 false', () => {
    const result = access({ permissionMap: {} });

    expect(result.canViewDemoTicket).toBe(false);
    expect(result.canCreateDemoTicket).toBe(false);
    expect(result.canUpdateDemoTicket).toBe(false);
    expect(result.canDeleteDemoTicket).toBe(false);
  });

  it('initialState 为 undefined 时不抛错、全部为 false', () => {
    const result = access(undefined);

    expect(result.canViewDemoTicket).toBe(false);
    expect(result.canCreateDemoTicket).toBe(false);
    expect(result.canAdmin).toBe(false);
  });

  it('只有菜单码时能进页面，但按钮全部隐藏', () => {
    const result = access({
      permissionMap: { [PERMISSION.menuTicket]: true },
    });

    expect(result.canViewDemoTicket).toBe(true);
    expect(result.canCreateDemoTicket).toBe(false);
  });

  it('按钮码与接口码互不影响 —— 这是「按钮不是安全边界」的由来', () => {
    // 只有按钮码、没有接口码：按钮显示，但接口调用会 403
    const onlyButton = access({
      permissionMap: { [PERMISSION.buttonTicketCreate]: true },
    });
    expect(onlyButton.canCreateDemoTicket).toBe(true);

    // 只有接口码、没有按钮码：按钮隐藏，但接口本身是通的
    const onlyApi = access({
      permissionMap: { [PERMISSION.apiTicketCreate]: true },
    });
    expect(onlyApi.canCreateDemoTicket).toBe(false);
  });

  it('三个按钮码各自独立', () => {
    const result = access({
      permissionMap: {
        [PERMISSION.buttonTicketUpdate]: true,
        [PERMISSION.buttonTicketDelete]: true,
      },
    });

    expect(result.canCreateDemoTicket).toBe(false);
    expect(result.canUpdateDemoTicket).toBe(true);
    expect(result.canDeleteDemoTicket).toBe(true);
  });
});
