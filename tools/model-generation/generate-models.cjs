const { readFile, mkdir, rm, writeFile } = require('node:fs/promises');
const path = require('node:path');
const { JavaGenerator, ConstrainedDictionaryModel } = require('@asyncapi/modelina');
const YAML = require('yaml');

const projectRoot = path.resolve(__dirname, '../..');
const packageName = 'com.osint.model';

// Modelina's Jackson class preset does not annotate record components. Keep wire
// names explicit and collect additional fields allowed by the upstream schemas.
const jacksonRecords = {
  record: {
    self({ renderer, content }) {
      renderer.dependencyManager.addDependency('import com.fasterxml.jackson.annotation.*;');
      return content;
    },
    property({ property, content }) {
      const additional = property.property instanceof ConstrainedDictionaryModel
        && property.property.serializationType === 'unwrap';
      const annotations = additional
        ? '@JsonAnySetter @JsonAnyGetter'
        : `@JsonProperty(${JSON.stringify(property.unconstrainedPropertyName)})`;
      return `${annotations} ${content}`;
    }
  }
};

async function generate() {
  const sourceDirectory = process.env.EAGLE_EYE_GENERATED_SOURCES;
  if (!sourceDirectory) throw new Error('EAGLE_EYE_GENERATED_SOURCES must name the generated source directory');
  const document = YAML.parse(await readFile(path.join(projectRoot,
    'docs/allnewsapi-news-search-response.asyncapi.yaml'), 'utf8'));
  // The HTTP contract intentionally has no async messages. Pass its response
  // component directly as JSON Schema, retaining the same reference graph.
  const root = document.components.schemas.AllNewsApiSearchResponse;
  const schema = JSON.parse(JSON.stringify({
    $schema: 'http://json-schema.org/draft-07/schema#',
    ...root,
    title: 'AllNewsApiSearchResponse',
    definitions: document.components.schemas
  }).replaceAll('#/components/schemas/', '#/definitions/'));
  const generator = new JavaGenerator({
    modelType: 'record',
    collectionType: 'List',
    presets: [{ preset: jacksonRecords }]
  });
  const models = await generator.generateCompleteModels(schema, { packageName });
  if (!models.some(model => model.modelName === 'AllNewsApiSearchResponse')) {
    throw new Error('The response model was not generated');
  }
  const output = path.join(path.resolve(sourceDirectory), ...packageName.split('.'));
  await rm(output, { recursive: true, force: true });
  await mkdir(output, { recursive: true });
  for (const model of models.sort((a, b) => a.modelName.localeCompare(b.modelName))) {
    await writeFile(path.join(output, `${model.modelName}.java`),
      '// Generated from the AllNewsAPI contract. Edit the schema, not this file.\n'
      + model.result + '\n');
  }
  console.log(`Generated ${models.length} Java records in ${output}`);
}

generate().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
