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
  const document = JSON.parse(await readFile(path.join(projectRoot,
    'docs/schemas/allnewsapi-article.schema.json'), 'utf8'));
  // Keep the send/receive perspectives on the same payload before generating types.
  for (const [file, operation, action] of [
    ['collector-raw-reports-outbound.asyncapi.yaml', 'publishRawReport', 'send'],
    ['eagle-eye-raw-reports-inbound.asyncapi.yaml', 'receiveRawReport', 'receive']
  ]) {
    const contract = YAML.parse(await readFile(path.join(projectRoot, 'docs', file), 'utf8'));
    if (contract.operations?.[operation]?.action !== action
        || contract.components?.messages?.RawReport?.payload?.$ref !== './schemas/raw-report.schema.json') {
      throw new Error(`Unexpected operation or payload reference in ${file}`);
    }
  }
  const envelope = JSON.parse(await readFile(path.join(projectRoot, 'docs/schemas/raw-report.schema.json'), 'utf8'));
  if (!envelope.properties?.article?.anyOf?.some(option => option.$ref === './allnewsapi-article.schema.json')) {
    throw new Error('RawReport must reference the shared provider article schema');
  }
  // Generate only provider article types referenced by the shared Kafka payload.
  const schema = document;
  const generator = new JavaGenerator({
    modelType: 'record',
    collectionType: 'List',
    presets: [{ preset: jacksonRecords }]
  });
  const models = await generator.generateCompleteModels(schema, { packageName });
  if (!models.some(model => model.modelName === 'AllNewsApiArticle')) {
    throw new Error('The article model was not generated');
  }
  const output = path.join(path.resolve(sourceDirectory), ...packageName.split('.'));
  await rm(output, { recursive: true, force: true });
  await mkdir(output, { recursive: true });
  for (const model of models.sort((a, b) => a.modelName.localeCompare(b.modelName))) {
    await writeFile(path.join(output, `${model.modelName}.java`),
      '// Generated from the article payload schema. Edit the schema, not this file.\n'
      + model.result + '\n');
  }
  console.log(`Generated ${models.length} Java records in ${output}`);
}

generate().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
