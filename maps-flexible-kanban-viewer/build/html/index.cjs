// html-webpack-plugin expects a promise of HTML, while SWC returns a code object.
const { minify } = require("@swc/html");

exports.minify = async (html) => {
  const { code, errors } = await minify(html, {
    quotes: true,
    tagOmission: false,
    minifyJs: false,
    minifyCss: false,
  });
  if (errors?.length) throw new Error(JSON.stringify(errors));
  return code;
};
