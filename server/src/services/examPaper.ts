import * as cheerio from 'cheerio';
import { cleanText, classifyQuestionType } from '../chaoxing/parsers.ts';

/** 整卷预览/已批阅页的结构化提取；只读取页面公开内容，不绕过考试限制。 */

export interface ExamPaperQuestion {
  id: string;
  type: string;
  stem: string;
  options: string[];
  answer?: string;
  explanation?: string;
  images?: string[];
  unsupported?: boolean;
}

export interface ExamPaperResult {
  questions: ExamPaperQuestion[];
  unsupportedCount: number;
}

function visibleText($: cheerio.CheerioAPI, el: cheerio.Cheerio<any>): string {
  return cleanText(el.text());
}

function optionText($: cheerio.CheerioAPI, el: cheerio.Cheerio<any>, index: number): string {
  const label = String.fromCharCode(65 + index);
  const text = visibleText($, el);
  return text || label;
}

/** 读取预览/阅卷页中的 .TiMu / .questionLi / .eye_over 题目；缺题面或缺选项不猜测。 */
export function extractExamPaper(html: string): ExamPaperResult {
  const $ = cheerio.load(html);
  const nodes = $('.TiMu, .questionLi, .eye_over').filter((_, el) => {
    const node = $(el);
    return !node.parent().closest('.TiMu, .questionLi').length;
  });
  const questions: ExamPaperQuestion[] = [];
  let index = 0;
  nodes.each((_, el) => {
    const node = $(el);
    const id = String(node.attr('data') || node.attr('data-qid') || node.attr('data-questionid') || node.find('input[name*="answer"]').first().attr('name') || `exam-${++index}`);
    const titleEl = node.find('.mark_name, .Zy_TItle, .question-title, .stem').first();
    const stem = cleanText((titleEl.length ? titleEl : node).text()).slice(0, 2000);
    const options: string[] = [];
    node.find('.answerBg, .Zy_ulTop > li, .num_option, li').each((i, opt) => {
      const t = optionText($, $(opt), i).replace(/^[A-Z][、.．:：]\s*/, '');
      if (t && !options.includes(t)) options.push(t);
    });
    const answerEl = node.find('.mark_answer .colorGreen, .correctAnswer, .rightAnswer, .mark_fill .colorGreen, [data-correct-answer]').first();
    const answer = String(answerEl.attr('data-correct-answer') || cleanText(answerEl.text())).trim().slice(0, 2000);
    const explanation = cleanText(node.find('.mark_answer, .analysis, .explain, .explanation').first().text()).slice(0, 4000);
    const label = cleanText(node.find('.newTestType, .newZy_TItle, .colorShallow, .questionType').first().text());
    const type = classifyQuestionType(label || stem, node.attr('data-type') || node.attr('data-qtype'));
    const images = node.find('img').map((_, img) => String($(img).attr('src') || $(img).attr('data-src') || '')).get().filter(Boolean).slice(0, 8);
    const unsupported = type === 'unknown' || (!options.length && !/shortanswer|completion|unknown/.test(type));
    questions.push({
      id, type, stem, options, ...(answer ? { answer } : {}), ...(explanation ? { explanation } : {}),
      ...(images.length ? { images } : {}), ...(unsupported ? { unsupported: true } : {}),
    });
  });
  return { questions, unsupportedCount: questions.filter((q) => q.unsupported).length };
}
