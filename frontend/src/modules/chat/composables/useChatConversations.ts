import { useRemoteChatConversations } from './useRemoteChatConversations';
import { useDemoChatConversations } from './useDemoChatConversations';
export type { Conversation, ChatMessage } from './useDemoChatConversations';
export function useChatConversations() { return import.meta.env.VITE_AI_MODE === 'demo' ? useDemoChatConversations() : useRemoteChatConversations(); }
