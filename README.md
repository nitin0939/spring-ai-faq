# Spring AI FAQ — RAG Demo

A minimal Spring AI project demonstrating **Retrieval-Augmented Generation (RAG)**: answer questions about a document by retrieving relevant chunks from a vector store and feeding them to an LLM as context.

Use this file to quickly refresh the concepts whenever you come back to Spring AI.

## What it does

`GET /faq?message=...` → embeds the question, finds the most similar chunks of a source document, injects them into a prompt template, and streams back an LLM-generated answer grounded in those chunks.

## Stack / setup quirks

- **Spring Boot 3.3.0**, Java 21, **Spring AI `1.0.0-M1`**
- Chat model: **Groq** (`llama-3.1-8b-instant`), accessed via the OpenAI-compatible client (`spring.ai.openai.base-url=https://api.groq.com/openai`)
- Embeddings: Groq has no embeddings API, so `spring.ai.openai.embedding.enabled=false` disables the OpenAI embedding client, and **`spring-ai-transformers-spring-boot-starter`** is used instead — a local ONNX model, no API key needed.
- API key comes from `${openai.api-key}` (set as an env var / VM option) even though it's actually a Groq key — that property name is fixed by the OpenAI starter.

## The RAG pipeline (this is the core concept)

```
Document (.txt) → TextReader → TokenTextSplitter → Documents (chunks)
                                                        │
                                                        ▼
                                          EmbeddingModel (ONNX, local)
                                                        │
                                                        ▼
                                          VectorStore (SimpleVectorStore)
                                                        │
                     query ──similaritySearch(topK)────▶│
                                                        │
                                                        ▼
                                   top-K chunks → PromptTemplate (+ question)
                                                        │
                                                        ▼
                                              ChatClient.prompt().stream()
                                                        │
                                                        ▼
                                                 streamed answer
```

### Key Spring AI building blocks

| Concept | Class | Where | Role |
|---|---|---|---|
| Read a source doc | `TextReader` | `RagConfiguration` | Loads a `.txt` file (from `classpath:/docs/...`) into `Document` objects |
| Chunk it | `TokenTextSplitter` | `RagConfiguration` | Splits large documents into token-sized chunks so embeddings stay meaningful and within model limits |
| Turn text into vectors | `EmbeddingModel` | injected bean (ONNX/transformers) | Converts each chunk into a float vector capturing semantic meaning |
| Store & search vectors | `VectorStore` / `SimpleVectorStore` | `RagConfiguration` bean, used in `FaqController` | In-memory (JSON-file-backed) store; `similaritySearch(SearchRequest)` finds the closest chunks to a query vector |
| Build the final prompt | `PromptTemplate` | `FaqController` | Fills a `.st` template (`rag-prompt-template.st`) with `{input}` (the question) and `{documents}` (retrieved chunks) |
| Talk to the LLM | `ChatClient` | `FaqController` | Fluent API to send the prompt and get a response; `.stream().content()` returns a reactive `Flux<String>` for token-by-token streaming |

## Persistence trick

`RagConfiguration.simpleVectorStore()` checks if a vector-store JSON file already exists on disk (`src/main/resources/data/nitin_vectorstore.json`):
- **Exists** → just `load()` it (skip re-embedding — fast startup).
- **Doesn't exist** → read the doc, split, embed, `add()` to the store, then `save()` it to disk for next time.

This is why re-running the app doesn't recompute embeddings every time — delete the JSON file if you change the source document and want it re-indexed.

## Files that matter

- `config/RagConfiguration.java` — builds the `VectorStore` bean (load-or-build-and-persist logic above)
- `controller/FaqController.java` — the `/faq` endpoint: retrieve → augment prompt → generate
- `resources/prompts/rag-prompt-template.st` — the prompt template (`{input}`, `{documents}` placeholders)
- `resources/docs/*.txt` — source documents that get embedded (currently: Olympic FAQ, a resume — swap the `@Value` resource in `RagConfiguration` to change which one is active)
- `resources/data/*.json` — the persisted vector store(s)
- `application.properties` — model + embedding config

## Running it

```bash
export openai_api_key=<your-groq-api-key>   # maps to ${openai.api-key}
./mvnw spring-boot:run
```

Then:

```
curl "http://localhost:8080/faq?message=summarize about Nitin"
```

## Things to remember (gotchas)

- Only **one** document is active at a time in `RagConfiguration` — the `resume` reader is wired up; the `faq` (Olympic) reader/lines are commented out. Swap both the `TextReader` and the `getVectorStoreFile()` filename together, or you'll query the wrong index.
- `topK` (currently `2` in `FaqController`) controls how many chunks get retrieved — too low misses context, too high adds noise/cost.
- If the LLM says "I don't know" but the answer is clearly in the doc, check: (1) did retrieval actually find the right chunk (`topK`, chunk size), (2) is the vector store stale (delete the JSON and let it re-embed).
