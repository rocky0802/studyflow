import type { Notification, NotificationApi, NotificationLevel, NotificationType } from '../types/notification.types';

/** Every authenticated session receives an isolated in-memory demo adapter. No business tasks execute. */
export function createMockNotificationApi(): NotificationApi {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const at = (days: number, hour: number, minute = 0) => {
    const date = new Date(today);
    date.setDate(date.getDate() - days);
    date.setHours(hour, minute);
    return date.toISOString();
  };
  const seeds: Array<[NotificationType, NotificationLevel, string, string, string, string, boolean, string]> = [
    ['knowledge', 'success', '《机器学习基础》已加入你的知识库', '文档解析与索引已完成，24 个知识片段已就绪，随时开启你的下一次探索。', '文档已完成 PDF 解析、文本分段与向量索引。共处理 32 页，生成 24 个知识片段。\n\n你可以在个人知识库中查看文档，或通过 AI 对话探索其中的知识。这里展示的是演示处理结果，未执行真实文档任务。', '个人知识库', false, at(0, 10, 42)],
    ['study', 'info', '留一点时间，巩固今天的收获', '「数据结构 · 二叉树」复习任务将在今天 20:00 开始。', '你安排的「数据结构 · 二叉树」复习任务将在今天 20:00 开始，建议预留 25 分钟。\n\n回顾遍历方式，尝试独立完成一道练习题，让知识真正留下来。', '学习计划', false, at(0, 10, 15)],
    ['recording', 'success', '课堂录音的 AI 总结准备好了', '「高等数学 · 第十二讲」已完成转写，重点和待复习内容已整理。', '录音时长 45 分钟，演示转写已完成。\n\n本节重点：多元函数微分、偏导数与全微分的应用。总结包括课堂提纲、关键概念和三条复习建议。\n\n这是演示消息，真实课堂笔记需等待录音业务与后端接入。', '智能录音', false, at(0, 9, 38)],
    ['model', 'error', '模型服务暂时无法连接', 'DeepSeek 请求超时，请检查网络或模型服务配置后重试。', '模型服务 DeepSeek 在处理请求时超时。\n\n错误类型：连接超时（演示）\n建议：检查服务商地址、网络连接与可用额度，随后在模型服务页面重新测试连接。\n\n此通知未发起真实模型请求。', '模型服务', false, at(0, 9, 12)],
    ['ocr', 'success', '图片中的文字已提取完成', '「线性代数课堂板书.png」识别完成，提取内容可前往 OCR 识别查看。', '演示图片的文字提取已完成，结果包含矩阵运算和线性方程组的课堂板书。\n\n真实识别结果将在 OCR 业务与后端接入后提供。', 'OCR 识别', false, at(0, 8, 56)],
    ['bot', 'warning', 'QQ Bot 连接已断开', '机器人暂时离线，站内消息仍会保留。你可以前往检查连接配置。', 'QQ Bot 当前处于离线状态，推送暂不可用。站内通知记录不会受到影响。请在 QQ Bot 页面检查配置。此状态仅为演示。', 'QQ Bot', false, at(1, 19, 30)],
    ['system', 'info', '让学习动态，在这里有序汇集', '欢迎使用消息中心，学习提醒、处理结果与系统动态都可以在这里找到。', '欢迎来到 StudyFlow 消息中心。\n\n你可以按类型筛选消息、搜索内容，也可以批量整理已读记录。点击右上角的消息设置，自定义未来的提醒偏好。', 'StudyFlow', true, at(1, 16, 20)],
    ['knowledge', 'success', '《计算机网络》文档索引已更新', '新增内容已完成索引，知识库已准备好为你的学习提供帮助。', '《计算机网络》的演示索引已更新。文档分段与向量化处理结果可在后端接入后查看。', '个人知识库', true, at(1, 14, 5)],
    ['study', 'warning', '还有一个学习任务等待完成', '「英语阅读 · 每日练习」已到期，花 15 分钟完成今天的小目标。', '「英语阅读 · 每日练习」演示任务已到期。可以前往定时任务查看安排，并根据实际学习进度调整计划。', '学习计划', true, at(2, 18)],
    ['recording', 'success', '「软件工程」课堂总结已生成', '课堂重点与行动清单已整理完成，回顾起来更轻松。', '演示课堂总结已生成。包含需求分析、迭代开发与软件测试三个主题。真实内容将在后端接入后提供。', '智能录音', true, at(3, 15, 40)],
    ['bot', 'success', '学习提醒已发送至 QQ Bot', '「周末学习计划」演示推送记录已生成。', '这是 QQ Bot 推送结果的演示记录，未向任何 QQ 账户发送消息。实际推送依赖真实 Bot 配置与后端服务。', 'QQ Bot', true, at(5, 9)],
    ['model', 'warning', '留意模型服务的可用额度', '当前演示服务的额度即将用尽，建议检查服务商账户。', '演示服务的可用额度不足 10%。请到模型服务中检查服务商配置，并在服务商账户查看真实用量。这里没有查询真实额度。', '模型服务', true, at(6, 11)],
    ['system', 'info', 'StudyFlow 的一点新变化', '深色模式与界面偏好设置已上线，打造更适合你的学习空间。', '现在可以通过顶部主题按钮切换浅色与深色模式，也可以在系统设置中选择跟随系统。', '系统公告', true, at(9, 12)],
    ['ocr', 'success', '「学习资料.jpg」文字提取已完成', '演示识别结果已整理，随时回顾你的学习资料。', '这是一条较早的演示识别通知。真实识别内容需等待 OCR 服务接入。', 'OCR 识别', true, at(12, 10)]
  ];
  const routes: Record<NotificationType, string> = { study: '/scheduler', knowledge: '/knowledge', recording: '/recording', ocr: '/ocr', bot: '/bot', model: '/providers', system: '/settings' };
  let records: Notification[] = seeds.map(([type, level, title, summary, content, source, read, createdAt], index) => ({ id: `demo-${index + 1}`, type, level, title, summary, content, source, read, createdAt, readAt: read ? createdAt : undefined, actionUrl: routes[type] }));
  const wait = () => new Promise<void>(resolve => setTimeout(resolve, 180));
  const find = (id: string) => {
    const item = records.find(record => record.id === id);
    if (!item) throw new Error('消息不存在或已被删除。');
    return item;
  };
  const mark = (ids: string[], read: boolean) => ids.forEach(id => Object.assign(find(id), { read, readAt: read ? new Date().toISOString() : undefined }));
  return {
    async list(query) {
      await wait();
      const keyword = query.keyword?.trim().toLocaleLowerCase();
      const matches = records.filter(item => (!query.type || item.type === query.type) && (query.read === undefined || item.read === query.read) && (!keyword || `${item.title} ${item.content} ${item.summary || ''}`.toLocaleLowerCase().includes(keyword))).sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));
      return { items: structuredClone(matches.slice((query.page - 1) * query.pageSize, query.page * query.pageSize)), total: matches.length };
    },
    async summary() { await wait(); const unreadCount = records.filter(item => !item.read).length; return { totalCount: records.length, unreadCount, readCount: records.length - unreadCount }; },
    async unreadCount() { await wait(); return records.filter(item => !item.read).length; },
    async detail(id) { await wait(); return structuredClone(find(id)); },
    async markRead(id, read) { await wait(); mark([id], read); },
    async markAllRead() { await wait(); mark(records.map(item => item.id), true); },
    async remove(id) { await wait(); find(id); records = records.filter(item => item.id !== id); },
    async batchRead(ids) { await wait(); ids.forEach(find); mark(ids, true); },
    async batchDelete(ids) { await wait(); ids.forEach(find); records = records.filter(item => !ids.includes(item.id)); }
  };
}
