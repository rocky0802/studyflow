export type MediaKind = 'microphone' | 'camera';
export type MediaPermission = PermissionState | 'insecure' | 'unsupported' | 'unqueryable' | 'failed';

export async function inspectMedia(kind: MediaKind): Promise<MediaPermission> {
  if (!globalThis.isSecureContext) return 'insecure';
  if (!navigator.mediaDevices?.getUserMedia) return 'unsupported';
  if (!navigator.permissions?.query) return 'unqueryable';
  try {
    return (await navigator.permissions.query({ name: kind as PermissionName })).state;
  } catch (e) {
    return e instanceof TypeError || (e instanceof DOMException && e.name === 'NotSupportedError') ? 'unqueryable' : 'failed';
  }
}

export async function testMedia(kind: MediaKind): Promise<{ state: MediaPermission; message: string }> {
  if (!globalThis.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
    return { state: globalThis.isSecureContext ? 'unsupported' : 'insecure', message: '' };
  }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: kind === 'microphone', video: kind === 'camera' });
    for (const track of stream.getTracks()) track.stop();
    return { state: 'granted', message: '授权测试成功，设备已释放。' };
  } catch (e) {
    const name = e instanceof DOMException ? e.name : '';
    const state = await inspectMedia(kind);
    if (name === 'NotAllowedError' || name === 'SecurityError') {
      return { state, message: '本次请求未获准，请检查浏览器站点权限和系统隐私设置。' };
    }
    return { state, message: name === 'NotFoundError' ? '未找到可用设备。'
      : name === 'NotReadableError' ? '设备不可读取，可能被其他应用占用或受系统限制。' : '无法启用设备，请检查设备连接和系统权限。' };
  }
}
