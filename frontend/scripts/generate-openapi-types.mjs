#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';

const inputPath = path.resolve(process.argv[2] || 'openapi/openapi.json');
const outputPath = path.resolve(process.argv[3] || 'src/types/openapi.generated.ts');

const spec = JSON.parse(fs.readFileSync(inputPath, 'utf8'));

function safeKey(name) {
  return /^[A-Za-z_$][A-Za-z0-9_$]*$/.test(name) ? name : JSON.stringify(name);
}

function schemaToTs(schema, indent = 4) {
  if (!schema || typeof schema !== 'object') return 'unknown';

  if (schema.$ref) {
    const match = schema.$ref.match(/^#\/components\/schemas\/(.+)$/);
    if (match) {
      return `components['schemas'][${JSON.stringify(match[1])}]`;
    }
    return 'unknown';
  }

  if (Array.isArray(schema.allOf) && schema.allOf.length > 0) {
    return schema.allOf.map((sub) => `(${schemaToTs(sub, indent)})`).join(' & ');
  }

  const unionList = schema.oneOf || schema.anyOf;
  if (Array.isArray(unionList) && unionList.length > 0) {
    return unionList.map((sub) => `(${schemaToTs(sub, indent)})`).join(' | ');
  }

  if (Array.isArray(schema.enum) && schema.enum.length > 0) {
    const literalUnion = schema.enum
      .map((val) => (typeof val === 'string' ? JSON.stringify(val) : String(val)))
      .join(' | ');
    return schema.nullable ? `${literalUnion} | null` : literalUnion;
  }

  let tsType = 'unknown';

  switch (schema.type) {
    case 'string':
      tsType = schema.format === 'binary' ? 'Blob | string' : 'string';
      break;
    case 'integer':
    case 'number':
      tsType = 'number';
      break;
    case 'boolean':
      tsType = 'boolean';
      break;
    case 'array': {
      const itemType = schemaToTs(schema.items, indent);
      tsType = `Array<${itemType}>`;
      break;
    }
    case 'object':
    default: {
      const hasProps = schema.properties && Object.keys(schema.properties).length > 0;
      if (hasProps) {
        const requiredSet = new Set(Array.isArray(schema.required) ? schema.required : []);
        const pad = ' '.repeat(indent + 2);
        const closePad = ' '.repeat(indent);
        const lines = Object.entries(schema.properties).map(([propName, propSchema]) => {
          const optionalFlag = requiredSet.has(propName) ? '' : '?';
          return `${pad}${safeKey(propName)}${optionalFlag}: ${schemaToTs(propSchema, indent + 2)};`;
        });
        if (schema.additionalProperties) {
          const extraType = schema.additionalProperties === true
            ? 'unknown'
            : schemaToTs(schema.additionalProperties, indent + 2);
          lines.push(`${pad}[key: string]: ${extraType};`);
        }
        tsType = `{\n${lines.join('\n')}\n${closePad}}`;
      } else if (schema.additionalProperties) {
        const valType = schema.additionalProperties === true
          ? 'unknown'
          : schemaToTs(schema.additionalProperties, indent);
        tsType = `Record<string, ${valType}>`;
      } else if (schema.type === 'object') {
        tsType = 'Record<string, unknown>';
      }
      break;
    }
  }

  if (schema.nullable && !tsType.endsWith('| null')) {
    return `${tsType} | null`;
  }
  return tsType;
}

function resolveResponseType(responses = {}) {
  const okEntry = responses['200'] || responses['201'] || responses['202'] || responses['204'];
  if (!okEntry || !okEntry.content) return 'void';
  const jsonContent = okEntry.content['application/json'] || okEntry.content['*/*'];
  if (jsonContent?.schema) {
    return schemaToTs(jsonContent.schema, 8);
  }
  if (okEntry.content['application/pdf'] || okEntry.content['application/octet-stream'] || okEntry.content['text/csv']) {
    return 'Blob';
  }
  return 'unknown';
}

function resolveRequestBodyType(requestBody) {
  if (!requestBody?.content) return null;
  const jsonContent = requestBody.content['application/json'];
  if (jsonContent?.schema) return schemaToTs(jsonContent.schema, 8);
  const multipartContent = requestBody.content['multipart/form-data'];
  if (multipartContent) return 'FormData';
  return 'unknown';
}

const schemas = spec.components?.schemas || {};
const schemaLines = Object.keys(schemas)
  .sort()
  .map((name) => `    ${safeKey(name)}: ${schemaToTs(schemas[name], 4)};`)
  .join('\n');

const pathEntries = Object.keys(spec.paths || {})
  .sort()
  .map((route) => {
    const methods = spec.paths[route];
    const methodLines = Object.entries(methods)
      .filter(([method]) => ['get', 'post', 'put', 'patch', 'delete'].includes(method.toLowerCase()))
      .map(([method, op]) => {
        const reqType = resolveRequestBodyType(op.requestBody);
        const resType = resolveResponseType(op.responses);
        const fields = [];
        if (reqType) fields.push(`        requestBody: ${reqType};`);
        fields.push(`        response: ${resType};`);
        return `      ${method.toLowerCase()}: {\n${fields.join('\n')}\n      };`;
      })
      .join('\n');
    return `    ${JSON.stringify(route)}: {\n${methodLines}\n    };`;
  })
  .join('\n');

const banner = `/**
 * Auto-generated from Spring Boot OpenAPI 3 specification (${path.basename(inputPath)}).
 * Do not edit manually — regenerate with: npm run openapi:generate
 */

`;

const output = `${banner}export interface components {\n  schemas: {\n${schemaLines}\n  };\n}\n\nexport interface paths {\n${pathEntries}\n}\n\nexport type Schema<K extends keyof components['schemas']> = components['schemas'][K];\n`;

fs.mkdirSync(path.dirname(outputPath), { recursive: true });
fs.writeFileSync(outputPath, output, 'utf8');
console.log(`Generated ${outputPath} (${Object.keys(schemas).length} schemas, ${Object.keys(spec.paths || {}).length} paths)`);
