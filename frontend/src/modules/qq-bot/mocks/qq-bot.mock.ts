import type { BotLog, BotMessage, BotStatistics, QQBot } from '../types/qq-bot.types';

const now = new Date();
const iso = (minutesAgo: number) => new Date(now.getTime() - minutesAgo * 60_000).toISOString();

export const mockBots: QQBot[] = [
  {
    id: 'bot-study-buddy', name: '小流学习助手', description: '陪你整理课程内容、解答学习问题。', protocol: 'qq-official', status: 'running', modelId: 'deepseek-chat', knowledgeBaseIds: ['kb-algorithm'],
    capabilities: ['chat', 'knowledge', 'summary', 'quiz', 'plan', 'reminder', 'notes'], privateChatEnabled: true, groupChatEnabled: true, mentionRequired: true,
    startedAt: iso(4200), lastHeartbeatAt: iso(1), createdAt: iso(10080), updatedAt: iso(1)
  },
  {
    id: 'bot-course-group', name: '课程群答疑 Bot', description: '为课程群提供资料检索和知识点解释。', protocol: 'onebot11', status: 'stopped', modelId: 'qwen-turbo', knowledgeBaseIds: [],
    capabilities: ['chat', 'knowledge', 'summary'], privateChatEnabled: false, groupChatEnabled: true, mentionRequired: true,
    lastHeartbeatAt: iso(850), createdAt: iso(20160), updatedAt: iso(850)
  }
];

export const mockStatistics: BotStatistics = { totalBots: 2, onlineBots: 1, todayMessages: 28, averageResponseMs: 1260 };

export const mockMessages: BotMessage[] = [
  { id: 'm1', botId: 'bot-study-buddy', direction: 'incoming', source: 'private', senderDisplayName: '林同学', content: '请解释一下 Java 中的多态。', status: 'success', responseTimeMs: 1120, createdAt: iso(12) },
  { id: 'm2', botId: 'bot-study-buddy', direction: 'outgoing', source: 'private', senderDisplayName: '小流学习助手', content: '多态指同一操作作用于不同对象时，可以有不同的解释和行为。', status: 'success', responseTimeMs: 1120, createdAt: iso(12) },
  { id: 'm3', botId: 'bot-study-buddy', direction: 'incoming', source: 'group', senderDisplayName: '数据结构学习群', content: '@小流 生成 5 道红黑树复习题', status: 'success', responseTimeMs: 1480, createdAt: iso(48) },
  { id: 'm4', botId: 'bot-course-group', direction: 'incoming', source: 'group', senderDisplayName: '操作系统课程群', content: '@课程群答疑 Bot 帮我总结这段笔记', status: 'failed', createdAt: iso(96) }
];

export const mockLogs: BotLog[] = [
  { id: 'l1', botId: 'bot-study-buddy', level: 'INFO', category: '心跳事件', message: '连接心跳正常，延迟 84ms', createdAt: iso(1) },
  { id: 'l2', botId: 'bot-study-buddy', level: 'INFO', category: 'AI 模型调用', message: '请求已完成，模型 deepseek-chat，耗时 1120ms', createdAt: iso(12) },
  { id: 'l3', botId: 'bot-course-group', level: 'WARN', category: '连接事件', message: '机器人已停止，等待手动启动', createdAt: iso(850) },
  { id: 'l4', botId: 'bot-course-group', level: 'ERROR', category: '异常事件', message: '连接测试未执行，后端接口尚未接入', createdAt: iso(851) }
];
