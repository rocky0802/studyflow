import type { ModelConfig, ModelRouting, ModelType, Operation } from '../types/provider.types';
export const effortLabels:Record<string,string>={none:'关闭',low:'低',medium:'中',high:'高',xhigh:'极高'};

export const protocols: Record<string, string> = {
  OPENAI_CHAT_COMPLETIONS: 'chat/completions', OPENAI_RESPONSES: 'responses',
  OPENAI_IMAGE_GENERATIONS: 'images/generations', OPENAI_IMAGE_EDITS: 'images/edits',
  OPENAI_EMBEDDINGS: 'embeddings', OPENAI_AUDIO_TRANSCRIPTIONS: 'audio/transcriptions',
  RERANK: 'rerank'
};
export const required: Record<string, string[]> = {
  OPENAI_EMBEDDINGS: ['TEXT_INPUT','EMBEDDING'], RERANK:['RERANK'],
  OPENAI_AUDIO_TRANSCRIPTIONS: ['AUDIO_INPUT', 'SPEECH_TO_TEXT', 'TEXT_OUTPUT'],
  OPENAI_CHAT_COMPLETIONS: ['TEXT_INPUT', 'TEXT_OUTPUT'], OPENAI_RESPONSES: ['TEXT_INPUT', 'TEXT_OUTPUT'],
  OPENAI_IMAGE_GENERATIONS: ['TEXT_INPUT', 'IMAGE_GENERATION', 'IMAGE_OUTPUT'],
  OPENAI_IMAGE_EDITS: ['TEXT_INPUT', 'IMAGE_INPUT', 'IMAGE_OUTPUT', 'IMAGE_EDIT']
};
export const capabilityLabels: Record<string,string> = {
  VISION:'视觉理解', IMAGE_MASK:'PNG 遮罩', IMAGE_SIZE:'图片尺寸', IMAGE_QUALITY:'图片质量', IMAGE_COUNT:'图片张数',
  IMAGE_FORMAT:'图片输出格式', IMAGE_BACKGROUND:'背景类型', IMAGE_STYLE:'图片风格', IMAGE_RESPONSE_FORMAT:'响应格式',
  TEXT_INPUT: '文本输入', TEXT_OUTPUT: '文本输出', IMAGE_INPUT: '图片输入', IMAGE_OUTPUT: '图片输出',
  IMAGE_GENERATION: '生成图片', IMAGE_EDIT: '编辑图片', STREAMING: '流式输出', TOOL_CALLING: '工具调用',
  REASONING: '推理', STRUCTURED_OUTPUT: '结构化输出', EMBEDDING: '向量化', RERANK: '重排序', AUDIO_INPUT: '音频输入',
  AUDIO_OUTPUT: '音频输出', SPEECH_TO_TEXT: '语音识别', TEXT_TO_SPEECH: '语音合成', VIDEO_GENERATION: '生成视频', OCR: '文字识别'
};
export const typeProtocols: Record<ModelType,string> = {
  chat:'OPENAI_CHAT_COMPLETIONS', vision:'OPENAI_CHAT_COMPLETIONS', ocr:'OPENAI_CHAT_COMPLETIONS', image:'OPENAI_IMAGE_GENERATIONS',
  embedding:'OPENAI_EMBEDDINGS', asr:'OPENAI_AUDIO_TRANSCRIPTIONS', tts:'', video:'', rerank:'RERANK', unknown:''
};
export function routeFor(type: ModelType, provider?: string): ModelRouting {
  const protocol = type === 'chat' && provider === 'openai-responses' ? 'OPENAI_RESPONSES' : typeProtocols[type];
  const extras: Partial<Record<ModelType,string[]>> = { vision:['IMAGE_INPUT','VISION'], ocr:['IMAGE_INPUT','OCR'], tts:['TEXT_INPUT','TEXT_TO_SPEECH','AUDIO_OUTPUT'], video:['VIDEO_GENERATION'] };
  return { supportedProtocols: protocol ? [protocol] : [], defaultProtocol: protocol || null, defaultParameters:{}, capabilities:[...(required[protocol] || []), ...(extras[type] || [])] };
}
export function supports(model: ModelConfig, operation: Operation) {
  const r = model.routing;
  if (!model.enabled || !r) return false;
  const has = (p: string) => r.supportedProtocols.includes(p) && required[p]?.every(c => r.capabilities.includes(c));
  switch (operation) {
    case 'embedding': return has('OPENAI_EMBEDDINGS');
    case 'rerank': return has('RERANK');
    case 'generate': return has('OPENAI_IMAGE_GENERATIONS');
    case 'edit': return has('OPENAI_IMAGE_EDITS');
    case 'chat': return has('OPENAI_CHAT_COMPLETIONS') || has('OPENAI_RESPONSES');
    case 'asr': return has('OPENAI_AUDIO_TRANSCRIPTIONS');
    case 'vision': return (has('OPENAI_CHAT_COMPLETIONS') || has('OPENAI_RESPONSES')) && (r.capabilities.includes('VISION') || r.capabilities.includes('OCR') || r.capabilities.includes('IMAGE_INPUT') && !has('OPENAI_IMAGE_EDITS'));
    default: return false; // No inference adapter for reserved protocols yet.
  }
}
export function cleanParameters(values: Record<string, string | number>) {
  return Object.fromEntries(Object.entries(values).filter(([,value]) => value !== '' && value != null));
}

export function publicCapabilities(routing: ModelRouting): ModelConfig['capabilities'] {
  const labels: Record<string, ModelConfig['capabilities'][number]> = {
    TEXT_OUTPUT: 'text', STREAMING: 'streaming', TOOL_CALLING: 'tool-calling', REASONING: 'reasoning',
    STRUCTURED_OUTPUT: 'structured-output'
  };
  const values = routing.capabilities.flatMap(capability => labels[capability] ? [labels[capability]] : []);
  if (routing.capabilities.includes('VISION') || routing.capabilities.includes('OCR') || routing.capabilities.includes('IMAGE_INPUT') && routing.supportedProtocols.some(p => ['OPENAI_CHAT_COMPLETIONS', 'OPENAI_RESPONSES'].includes(p))) values.push('vision');
  return [...new Set(values)];
}
