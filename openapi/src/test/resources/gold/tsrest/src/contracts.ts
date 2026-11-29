import { initContract } from "@ts-rest/core";
import { adminConfig } from "./admin/config.contract";
import { adminLoggers } from "./admin/loggers.contract";
import { auth } from "./auth.contract";
import { categories } from "./categories.contract";
import { expressions } from "./expressions.contract";
import { graphs } from "./graphs.contract";
import { health } from "./health.contract";
import { me } from "./me.contract";
import { payments } from "./payments.contract";
import { projects } from "./projects.contract";
import { users } from "./users.contract";
import { webhooks } from "./webhooks.contract";

export const contracts = initContract().router({
  admin: {
    config: adminConfig,
    loggers: adminLoggers
  },
  auth,
  categories,
  expressions,
  graphs,
  health,
  me,
  payments,
  projects,
  users,
  webhooks
});
