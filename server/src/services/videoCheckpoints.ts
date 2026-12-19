import { get, run } from '../db.ts';

/** 视频播放位置检查点（毫秒）；只用于恢复，不替代学习通服务端任务点回查。 */

export function getVideoCheckpointMs(taskId: string, objectId: string): number {
  if (!taskId || !objectId) return 0;
  const row = get<{ played_ms: number }>('SELECT played_ms FROM video_checkpoints WHERE task_id = ? AND object_id = ?', taskId, objectId);
  const value = Number(row?.played_ms || 0);
  return Number.isFinite(value) && value > 0 ? Math.floor(value) : 0;
}

/** 只前进不回退；重播不会把已有检查点清零。 */
export function saveVideoCheckpointMs(taskId: string, objectId: string, playedMs: number): boolean {
  if (!taskId || !objectId) return false;
  const value = Math.max(0, Math.floor(Number(playedMs) || 0));
  if (!value) return false;
  const now = new Date().toISOString();
  run(`INSERT INTO video_checkpoints(task_id, object_id, played_ms, updated_at) VALUES (?, ?, ?, ?)
       ON CONFLICT(task_id, object_id) DO UPDATE SET
         played_ms = MAX(video_checkpoints.played_ms, excluded.played_ms), updated_at = excluded.updated_at`,
    taskId, objectId, value, now);
  return true;
}

export function clearVideoCheckpoint(taskId: string, objectId: string): void {
  if (!taskId || !objectId) return;
  run('DELETE FROM video_checkpoints WHERE task_id = ? AND object_id = ?', taskId, objectId);
}
