import type { ProviderPreset } from '../types/provider.types';

export const providerPresets: ProviderPreset[] = [
  { id: 'openai', name: 'OpenAI', group: 'international', aliases: ['GPT', 'ChatGPT'], logo: 'O', protocol: 'openai-chat-completions', baseUrl: 'https://api.openai.com/v1', website: 'https://openai.com', docs: 'https://platform.openai.com/docs', description: 'GPT 系列模型与 OpenAI API。', supportsDiscovery: true },
  { id: 'anthropic', name: 'Anthropic Claude', group: 'international', aliases: ['Claude'], logo: 'A', protocol: 'anthropic-messages', baseUrl: 'https://api.anthropic.com', website: 'https://anthropic.com', docs: 'https://docs.anthropic.com', description: 'Claude 系列模型与 Messages API。', supportsDiscovery: false },
  { id: 'gemini', name: 'Google Gemini', group: 'international', aliases: ['Gemini'], logo: 'G', protocol: 'google-gemini', baseUrl: 'https://generativelanguage.googleapis.com', website: 'https://ai.google.dev', docs: 'https://ai.google.dev/docs', description: 'Gemini 多模态模型。', supportsDiscovery: true },
  { id: 'deepseek', name: 'DeepSeek', group: 'domestic', aliases: ['深度求索'], logo: 'D', protocol: 'openai-chat-completions', baseUrl: 'https://api.deepseek.com/v1', website: 'https://deepseek.com', docs: 'https://api-docs.deepseek.com', description: 'DeepSeek Chat 与 Reasoner 模型。', supportsDiscovery: true },
  { id: 'qwen', name: '阿里云百炼（Qwen）', group: 'domestic', aliases: ['通义千问', 'DashScope'], logo: 'Q', protocol: 'openai-chat-completions', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', website: 'https://bailian.console.aliyun.com', docs: 'https://help.aliyun.com/zh/model-studio', description: '通义千问模型与兼容接口。', supportsDiscovery: true },
  { id: 'zhipu', name: '智谱 AI（GLM）', group: 'domestic', aliases: ['GLM', '智谱'], logo: 'Z', protocol: 'openai-chat-completions', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', website: 'https://bigmodel.cn', docs: 'https://open.bigmodel.cn/dev/api', description: 'GLM 系列模型。', supportsDiscovery: true },
  { id: 'siliconflow', name: '硅基流动', group: 'domestic', aliases: ['SiliconFlow'], logo: 'S', protocol: 'openai-chat-completions', baseUrl: 'https://api.siliconflow.cn/v1', website: 'https://siliconflow.cn', docs: 'https://docs.siliconflow.cn', description: '聚合多种开源模型的推理平台。', supportsDiscovery: true },
  { id: 'ollama', name: 'Ollama', group: 'local', aliases: ['本地模型'], logo: 'L', protocol: 'openai-chat-completions', baseUrl: 'http://localhost:11434/v1', website: 'https://ollama.com', docs: 'https://github.com/ollama/ollama/blob/main/docs/openai.md', description: '本地运行开源模型。', supportsDiscovery: true }
];

export const providerGroupLabels = { international: '国际供应商', domestic: '国内供应商', local: '本地与模型网关' } as const;
