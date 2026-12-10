export default [
  {
    path: '/user',
    layout: false,
    routes: [
      {
        name: 'menu.login',
        path: '/user/login',
        component: './user/login',
      },
    ],
  },
  {
    path: '/welcome',
    name: 'menu.welcome',
    icon: 'smile',
    component: './Welcome',
  },
  {
    path: '/admin',
    name: 'menu.admin',
    icon: 'crown',
    access: 'canAdmin',
    routes: [
      {
        path: '/admin',
        redirect: '/admin/sub-page',
      },
      {
        path: '/admin/sub-page',
        name: 'menu.admin.sub-page',
        component: './Admin',
      },
    ],
  },
  {
    name: 'menu.list',
    icon: 'table',
    path: '/list',
    component: './table-list',
  },
  {
    name: 'menu.demo',
    icon: 'safety',
    path: '/demo',
    routes: [
      {
        path: '/demo',
        redirect: '/demo/ticket',
      },
      {
        path: '/demo/ticket',
        name: 'menu.demo.ticket',
        component: './demo/ticket',
        // 菜单码：没有它连这一页都进不来（直接敲 URL 会落到 403）
        access: 'canViewDemoTicket',
      },
      {
        path: '/demo/guard',
        name: 'menu.demo.guard',
        component: './demo/guard',
        access: 'canViewDemoTicket',
      },
    ],
  },
  {
    path: '/',
    redirect: '/welcome',
  },
  {
    component: './exception/404',
    layout: false,
    path: './*',
  },
];
