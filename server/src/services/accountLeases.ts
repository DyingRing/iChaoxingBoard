import { get, run } from '../db.ts';

/**
 * 账号级持久租约：同一账号串行、不同账号可并发。
 * 当前单账号自动化仍按全局视频信号量运行；本模块为多账号 UI/调度器提供可测试的互斥边界。
 */

export interface AccountLease {
  accountKey: string;
  ownerId: string;
  expiresAt: number;
}

export function accountLeaseKey(accountKey: string): string {
  return String(accountKey || '').trim().toLowerCase();
}

export function acquireAccountLease(accountKey: string, ownerId: string, ttlMs = 180_000): boolean {
  const key = accountLeaseKey(accountKey);
  const owner = String(ownerId || '').trim();
  if (!key || !owner) return false;
  const now = Date.now();
  const expiresAt = now + Math.max(5_000, Number(ttlMs) || 180_000);
  // 单条 UPSERT 在 SQLite 中原子完成：只有过期或同一 owner 才能接管。
  const result = run(`INSERT INTO account_leases(account_key, owner_id, expires_at, updated_at)
    VALUES (?, ?, ?, ?)
    ON CONFLICT(account_key) DO UPDATE SET owner_id = excluded.owner_id, expires_at = excluded.expires_at, updated_at = excluded.updated_at
    WHERE account_leases.expires_at <= ? OR account_leases.owner_id = excluded.owner_id`,
    key, owner, expiresAt, new Date(now).toISOString(), now);
  return result.changes > 0;
}

export function renewAccountLease(accountKey: string, ownerId: string, ttlMs = 180_000): boolean {
  const key = accountLeaseKey(accountKey);
  const owner = String(ownerId || '').trim();
  if (!key || !owner) return false;
  const expiresAt = Date.now() + Math.max(5_000, Number(ttlMs) || 180_000);
  const result = run('UPDATE account_leases SET expires_at = ?, updated_at = ? WHERE account_key = ? AND owner_id = ?',
    expiresAt, new Date().toISOString(), key, owner);
  return result.changes > 0;
}

export function releaseAccountLease(accountKey: string, ownerId: string): boolean {
  const result = run('DELETE FROM account_leases WHERE account_key = ? AND owner_id = ?', accountLeaseKey(accountKey), String(ownerId || '').trim());
  return result.changes > 0;
}

export function getAccountLease(accountKey: string): AccountLease | null {
  const row = get<any>('SELECT account_key, owner_id, expires_at FROM account_leases WHERE account_key = ?', accountLeaseKey(accountKey));
  if (!row || Number(row.expires_at) <= Date.now()) return null;
  return { accountKey: String(row.account_key), ownerId: String(row.owner_id), expiresAt: Number(row.expires_at) };
}
