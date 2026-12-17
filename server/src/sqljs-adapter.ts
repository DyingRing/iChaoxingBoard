import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import initSqlJs, { type Database, type SqlJsStatic } from 'sql.js';

const require = createRequire(import.meta.url);

function resolveWasmPath(): string {
  const configured = process.env.STUDY_SQLJS_WASM;
  if (configured) return path.resolve(configured);
  const bundled = path.join(path.dirname(fileURLToPath(import.meta.url)), 'sql-wasm.wasm');
  if (fs.existsSync(bundled)) return bundled;
  try {
    return require.resolve('sql.js/dist/sql-wasm.wasm');
  } catch {
    return bundled;
  }
}

/**
 * Node.js on Mobile 的预编译运行时是 Node 18，不包含 Node 22 的 node:sqlite。
 * 这里用 sql.js（SQLite WASM）实现同一套同步接口，桌面端仍优先使用内置 node:sqlite。
 */
export async function createSqlJsDatabase(dbPath: string): Promise<any> {
  const SQL: SqlJsStatic = await initSqlJs({ locateFile: () => resolveWasmPath() });
  const database = fs.existsSync(dbPath) && fs.statSync(dbPath).size > 0
    ? new SQL.Database(fs.readFileSync(dbPath))
    : new SQL.Database();
  fs.mkdirSync(path.dirname(dbPath), { recursive: true });
  let inTransaction = false;

  const persist = () => {
    if (inTransaction) return;
    const temp = `${dbPath}.tmp`;
    fs.writeFileSync(temp, Buffer.from(database.export()));
    fs.renameSync(temp, dbPath);
  };

  const normalize = (params: any[]): any[] => params.map((value) => {
    if (value === undefined) return null;
    if (typeof value === 'boolean') return value ? 1 : 0;
    return value;
  });

  class Statement {
    constructor(private readonly sql: string) {}

    private prepared(): any {
      const stmt = database.prepare(this.sql);
      return stmt;
    }

    run(...params: any[]): { changes: number; lastInsertRowid: number } {
      if (params.length > 0) database.run(this.sql, normalize(params));
      else database.run(this.sql);
      const changes = database.getRowsModified();
      const result = database.exec('SELECT last_insert_rowid() AS id');
      const lastInsertRowid = Number(result[0]?.values?.[0]?.[0] ?? 0);
      persist();
      return { changes, lastInsertRowid };
    }

    get(...params: any[]): any {
      const stmt = this.prepared();
      try {
        if (params.length > 0) stmt.bind(normalize(params));
        return stmt.step() ? stmt.getAsObject() : undefined;
      } finally {
        stmt.free();
      }
    }

    all(...params: any[]): any[] {
      const stmt = this.prepared();
      try {
        if (params.length > 0) stmt.bind(normalize(params));
        const rows: any[] = [];
        while (stmt.step()) rows.push(stmt.getAsObject());
        return rows;
      } finally {
        stmt.free();
      }
    }
  }

  return {
    exec(sql: string) {
      const first = sql.trim().split(/\s+/)[0]?.toUpperCase() || '';
      if (first === 'BEGIN' || first === 'START') inTransaction = true;
      database.exec(sql);
      if (first === 'COMMIT' || first === 'END' || first === 'ROLLBACK') inTransaction = false;
      persist();
    },
    prepare(sql: string) {
      return new Statement(sql);
    },
    close() {
      persist();
      database.close();
    },
  };
}
