import { createRequire } from 'node:module';
import { DB_PATH } from '../config.ts';

const require = createRequire(import.meta.url);
const { DatabaseSync } = require('node:sqlite') as { DatabaseSync: new (path: string) => any };

export const db: any = new DatabaseSync(DB_PATH);
