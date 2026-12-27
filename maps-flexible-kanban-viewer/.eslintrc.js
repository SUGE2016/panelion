
module.exports = {
    root: true,
    env: {
        node: true
    },
    //   extends: ["plugin:vue/essential", "eslint:recommended", "@vue/prettier"],
    extends: ["plugin:vue/essential"],
    parserOptions: {
        parser: "babel-eslint"
    },
    rules: {
        "no-console": "error",
        "no-debugger": process.env.NODE_ENV === "production" ? "warn" : "off"
    },
    overrides: [
        {
            files: ["src/util/diagnostics.js"],
            rules: { "no-console": ["error", { allow: ["warn"] }] }
        },
        {
            files: [
                "**/__tests__/*.{j,t}s?(x)",
                "**/tests/unit/**/*.spec.{j,t}s?(x)"
            ],
            env: {
                mocha: true
            }
        }
    ]
};
