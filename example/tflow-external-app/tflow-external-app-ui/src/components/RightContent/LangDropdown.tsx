import { CheckOutlined, GlobalOutlined } from '@ant-design/icons';
import { getLocale, setLocale } from '@umijs/max';
import type { MenuProps } from 'antd';
import { Button } from 'antd';
import { useMemo } from 'react';
import HeaderDropdown from '../HeaderDropdown';
import useHeaderActionStyles from './style';

const SUPPORTED_LOCALES = ['zh-CN', 'en-US'] as const;

const localeLabelMap: Record<string, { emoji: string; label: string }> = {
  'zh-CN': { emoji: '🇨🇳', label: '简体中文' },
  'en-US': { emoji: '🇺🇸', label: 'English' },
};

const timezoneLabelMap: Record<string, { label: string }> = {
  'Asia/Shanghai': { label: 'Asia/Shanghai (UTC+8)' },
  'America/Los_Angeles': { label: 'America/Los_Angeles (UTC-8)' },
  UTC: { label: 'UTC' },
};

const onLangClick: MenuProps['onClick'] = ({ key }) => {
  if (key.startsWith('lang-')) {
    setLocale(key.replace('lang-', ''), false);
  }
};

const onTimezoneClick: MenuProps['onClick'] = ({ key }) => {
  if (key.startsWith('tz-')) {
    const tz = key.replace('tz-', '');
    localStorage.setItem('timezone', tz);
    // Force reload to apply timezone header in requests
    window.location.reload();
  }
};

export const LangDropdown: React.FC = () => {
  const { styles } = useHeaderActionStyles();
  const currentLocale = getLocale();
  const currentTimezone = localStorage.getItem('timezone') || 'UTC';

  const supportedLocales = useMemo(
    () => SUPPORTED_LOCALES.filter((l) => l in localeLabelMap),
    [],
  );

  if (supportedLocales.length <= 1 && !currentTimezone) {
    return null;
  }

  const langItems: MenuProps['items'] = supportedLocales.map((locale) => ({
    key: `lang-${locale}`,
    icon:
      locale === currentLocale ? (
        <CheckOutlined style={{ color: '#52c41a' }} />
      ) : (
        <span style={{ display: 'inline-block', width: 14 }} />
      ),
    label: `${localeLabelMap[locale]?.emoji ?? ''} ${localeLabelMap[locale]?.label ?? locale}`,
  }));

  const timezoneItems: MenuProps['items'] = [
    { key: 'tz-Asia/Shanghai', label: timezoneLabelMap['Asia/Shanghai'].label },
    {
      key: 'tz-America/Los_Angeles',
      label: timezoneLabelMap['America/Los_Angeles'].label,
    },
    { key: 'tz-UTC', label: timezoneLabelMap.UTC.label },
    { type: 'divider' as const },
  ].map((item) => {
    if ('type' in item) return item;
    const tz = item.key?.replace('tz-', '');
    return {
      ...item,
      icon:
        tz === currentTimezone ? (
          <CheckOutlined style={{ color: '#52c41a' }} />
        ) : (
          <span style={{ display: 'inline-block', width: 14 }} />
        ),
    };
  });

  const menuItems: MenuProps['items'] = [
    ...langItems,
    { type: 'divider' as const },
    { type: 'group' as const, label: '时区 / Timezone' },
    ...timezoneItems,
  ];

  return (
    <HeaderDropdown
      placement="bottomRight"
      arrow
      menu={{
        selectedKeys: [`lang-${currentLocale}`],
        onClick: (e) => {
          if (e.key.startsWith('lang-')) {
            onLangClick(e);
          } else if (e.key.startsWith('tz-')) {
            onTimezoneClick(e);
          }
        },
        items: menuItems,
        style: { minWidth: 200 },
      }}
    >
      <Button type="text" className={styles.action} aria-label="语言切换">
        <GlobalOutlined />
      </Button>
    </HeaderDropdown>
  );
};
