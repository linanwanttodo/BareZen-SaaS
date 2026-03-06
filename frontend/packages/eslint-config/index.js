/**
 * 共享 ESLint 规则集合。
 *
 * 四个应用共享同一套基础规则；应用特有的规则留在各自配置中。
 */
export default {
  rules: {
    "no-console": ["warn", { allow: ["warn", "error"] }],
    eqeqeq: ["error", "always"],
    "prefer-const": "error",
  },
};
