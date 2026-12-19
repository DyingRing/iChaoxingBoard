export type AiQuestionType = 'single' | 'multiple' | 'judgement' | 'completion' | 'shortanswer' | 'matching' | 'ordering' | 'reading' | 'cloze' | 'unknown';

export interface AiSubQuestion {
  id: string;
  type: AiQuestionType;
  title: string;
  options: string[];
  images?: string[];
}

export interface AiQuestion {
  id: string;
  type: AiQuestionType;
  title: string;
  options: string[];
  images?: string[];
  /** 阅读理解/配比/阅读材料等复合题的子题；扁平表单仍按小题提交。 */
  subQuestions?: AiSubQuestion[];
  /** 阅读理解等复合题在扁平表单提交时的父题/小题元数据。 */
  parentId?: string;
  subQuestionIndex?: number;
  sharedStem?: string;
  /** 答案来源与验证状态；只作追踪，不替代页面回读/平台回执。 */
  source?: 'page' | 'memory' | 'bank' | 'ai';
  confidence?: number;
  explanation?: string;
  validation?: 'readback' | 'submitted' | 'unverified';
  draftAnswer?: string;
  candidateAnswer?: string;
  index?: number;
  traceId?: string;
}

export interface AiConfig {
  enabled?: boolean;
  endpoint?: string;
  apiKey?: string;
  model?: string;
  autoSubmit?: boolean;
  thinking?: boolean;
}
