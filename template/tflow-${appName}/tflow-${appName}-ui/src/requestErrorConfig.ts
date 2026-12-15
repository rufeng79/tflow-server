import type { RequestConfig } from '@umijs/max';
/* eslint-disable */
import { getIntl, getLocale, history, request } from '@umijs/max';
import { message, notification } from 'antd';
import type { AxiosResponse } from 'axios';
import { refreshToken } from './services/user/api';
import { getCurrentTenantId } from './utils/tenantContext';
import { APP_NAME } from './contants/contants';

// 错误处理方案： 错误类型
enum ErrorShowType {
  SILENT = 0,
  WARN_MESSAGE = 1,
  ERROR_MESSAGE = 2,
  NOTIFICATION = 3,
  REDIRECT = 9,
}

// 与后端约定的响应数据格式
interface ResponseStructure {
  success: boolean;
  data: unknown;
  errorCode?: number;
  errorMessage?: string;
  showType?: ErrorShowType;
}

/**
 * @name 错误处理
 * pro 自带的错误处理， 可以在这里做自己的改动
 * @doc https://umijs.org/docs/max/request#配置
 */
export const errorConfig: RequestConfig = {
  // 错误处理： umi@3 的错误处理方案。
  errorConfig: {
    // 错误抛出
    errorThrower: (res) => {
      const { success, data, errorCode, errorMessage, showType } =
        res as unknown as ResponseStructure;
      if (!success) {
        const error: any = new Error(errorMessage);
        error.name = 'BizError';
        error.info = { errorCode, errorMessage, showType, data };
        throw error; // 抛出自制的错误
      }
    },
    // 错误接收及处理
    errorHandler: async (
      error: any,
      opts: any,
      config?: any,
      resolve?: any,
      reject?: any,
    ) => {
      // 调用方显式要求自行处理 → 把 error 透传
      if (opts?.skipErrorHandler) {
        reject(error);
        return;
      }
      // 我们的 errorThrower 抛出的错误。
      if (error.name === 'BizError') {
        const errorInfo: ResponseStructure | undefined = error.info;
        if (errorInfo) {
          const { errorMessage, errorCode } = errorInfo;
          switch (errorInfo.showType) {
            case ErrorShowType.SILENT:
              // do nothing
              break;
            case ErrorShowType.WARN_MESSAGE:
              message.warning(errorMessage);
              break;
            case ErrorShowType.ERROR_MESSAGE:
              message.error(errorMessage);
              break;
            case ErrorShowType.NOTIFICATION:
              notification.open({
                title: errorCode,
                description: errorMessage,
              });
              break;
            case ErrorShowType.REDIRECT:
              window.location.href = '/user/login';
              break;
            default:
              message.error(errorMessage);
          }
          reject(error)
          return;
        }
      } else if (error.response) {
        // Axios 的错误
        // 请求成功发出且服务器也响应了状态码，但状态代码超出了 2xx 的范围
        // 401 未授权，重定向到登录页
        if (error.response?.status === 401) {
          try {
            await handleRefreshToken(error, opts, config, resolve);
            return;
          } catch (e) {
            // 如果不是登录页面，执行
            const redirectUri = encodeURIComponent(window.location.pathname);
            window.location.href = `/api/${APP_NAME}/login?redirect_uri=${redirectUri}`;
            message.error(error.response.data.errorMessage);
          }
          return;
        }
        // 403/404/500 跳对应错误页；避免与已有 path 重复触发相同跳转
        const status = error.response?.status;
        if (status === 403 || status === 404 || status === 500) {
          const errorPath = `/exception/${status}`;
          if (window.location.pathname !== errorPath) {
            history.push(errorPath);
          }
          message.error(`Response status:${status}`);
          return;
        }
      } else if (typeof navigator !== 'undefined' && !navigator.onLine) {
        message.error(
          getIntl().formatMessage({
            id: 'app.request.offline',
            defaultMessage:
              'Network unavailable. Please check your connection and try again.',
          }),
        );
      } else if (error.request) {
        message.error('None response! Please retry.');
      } else {
        message.error('Request error, please retry.');
      }

      reject(error);
    },
  },

  // 请求拦截器
  requestInterceptors: [
    (config: any) => {
      // 获取当前语言设置
      const locale = getLocale();
      // 获取时区设置，默认 UTC
      const timezone = localStorage.getItem('timezone') || 'UTC';
      // 平台用户切换过的商户；没切换就不带这个头
      const tenantId = getCurrentTenantId();

      // 设置 Accept-Language 和 Timezone 头
      config.headers = {
        ...config.headers,
        'Accept-Language': locale,
        'X-Timezone': timezone,
        ...(tenantId ? { 'X-Tenant-ID': tenantId } : {}),
      };

      return config;
    },
  ],

  // 响应拦截器
  responseInterceptors: [
    (response: AxiosResponse) => {
      return response;
    },
  ],
};

let isRefreshing = false;
let requestQueue: Array<(success: boolean) => void> = [];

const handleRefreshToken = async (
  error: any,
  opts: any,
  config: any,
  originResolve: any,
) => {
  const { getResponse = false } = config;

  if (isRefreshing) {
    // 当前正在刷新，把请求加入队列等待新token
    return new Promise((resolve, reject) => {
      requestQueue.push(async (success: boolean) => {
        if (success) {
          reject();
          return;
        }

        const res = await request(error.request.responseURL, {
          ...opts,
          getResponse: true,
        });
        originResolve(getResponse ? res : res.data);

        resolve(undefined);
      });
    });
  }

  isRefreshing = true;

  try {
    await refreshToken();
    // 调用刷新接口

    const res = await request(error.request.responseURL, {
      ...opts,
      getResponse: true,
    });
    originResolve(getResponse ? res : res.data);

    // 放行队列里等待的请求
    requestQueue.forEach((cb) => {
      cb(true);
    });
    requestQueue = [];

    return Promise.resolve();
  } catch (e) {
    // 放行队列里等待的请求
    requestQueue.forEach((cb) => {
      cb(false);
    });
    requestQueue = [];
    throw e;
  } finally {
    isRefreshing = false;
  }
};
