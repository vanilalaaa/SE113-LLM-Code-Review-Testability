import type { ReactElement, ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import en from '../core/infrastructure/i18n/locales/en.json';
import vi_ from '../core/infrastructure/i18n/locales/vi.json';

// Lab 1 TC-ONB-11 (Placement.Test.Online). Không dựng RN: thành phần giao diện được thay bằng tên chuỗi, gọi thẳng hàm
// màn hình rồi đọc cây phần tử. Kiểm đúng màn và ViewModel thật; chưa thay cho việc bật chế độ máy bay trên điện thoại.
const state = vi.hoisted(() => ({ online: true }));

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: (init: unknown) => {
    const value = typeof init === 'function' ? (init as () => unknown)() : init;
    return [value === true ? false : value, vi.fn()]; // loading = true lúc đầu: coi như đã đọc xong lượt dở (không có)
  },
  useCallback: (fn: unknown) => fn,
}));
vi.mock('react-native', () => ({ StyleSheet: { create: (s: unknown) => s }, Text: 'Text', View: 'View' }));
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }));
vi.mock('@react-navigation/native', () => ({ useNavigation: () => ({ navigate: vi.fn(), replace: vi.fn() }), useFocusEffect: vi.fn() }));
vi.mock('../core/ui/components', () => ({
  Button: 'Button', ChatBubble: 'ChatBubble', ConfirmDialog: 'ConfirmDialog', InlineAlert: 'InlineAlert', Mascot: 'Mascot',
  RankBadge: 'RankBadge', Screen: 'Screen',
}));
vi.mock('../core/ui/icons', () => ({ PelaIcon: 'PelaIcon' }));
vi.mock('../core/ui/theme', () => ({
  useTheme: () => ({ colors: {}, typeScale: {}, radii: { xl: 0 }, elevation: { sm: {} } }),
}));
vi.mock('../features/placement/presentation/AlreadyTakenNotice', () => ({ AlreadyTakenNotice: 'AlreadyTakenNotice' }));
vi.mock('../features/placement/presentation/useAlreadyTaken', () => ({ useAlreadyTaken: () => ({ visible: false }) }));
vi.mock('./UseCasesContext', () => ({ useUseCases: () => ({ placement: {}, onboarding: {} }) }));
vi.mock('./session/sessionStore', () => ({ useSession: () => 'user-1' }));
vi.mock('./hooks/useOnlineStatus', () => ({ useOnlineStatus: () => state.online }));

import { PlacementIntroScreen } from '../features/placement/presentation/PlacementIntroScreen';

type Props = { testID?: string; children?: ReactNode; footer?: ReactNode; disabled?: boolean; message?: string };

function byTestId(node: ReactNode, id: string): Props | null {
  if (Array.isArray(node)) {
    for (const child of node) {
      const found = byTestId(child as ReactNode, id);
      if (found) return found;
    }
    return null;
  }
  if (typeof node !== 'object' || node === null || !('props' in node)) return null;
  const props = (node as ReactElement<Props>).props;
  return props.testID === id ? props : (byTestId(props.footer, id) ?? byTestId(props.children, id));
}

describe('TC-ONB-11 Placement Intro khi mất mạng', () => {
  beforeEach(() => void (state.online = true));

  it('mất mạng: không bắt đầu được bài và có thông báo yêu cầu kết nối', () => {
    state.online = false;
    const screen = PlacementIntroScreen();
    expect(byTestId(screen, 'placement-start')?.disabled).toBe(true);
    expect(byTestId(screen, 'placement-from-beginning')?.disabled).toBe(true);
    expect(byTestId(screen, 'placement-offline')?.message).toBe('placement.intro.offline');
    expect(vi_.placement.intro.offline).toContain('kết nối mạng');
    expect(en.placement.intro.offline.toLowerCase()).toContain('connect');
  });

  it('có mạng: bắt đầu được, không có thông báo', () => {
    const screen = PlacementIntroScreen();
    expect(byTestId(screen, 'placement-start')?.disabled).toBe(false);
    expect(byTestId(screen, 'placement-offline')).toBeNull();
  });
});
