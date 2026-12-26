Bank Assistant AI

A Spring Boot backend that adds AI features to a banking application: a chat assistant that can look up real account data, a document Q&A service with source citations, and a complaint handler that classifies customer complaints, drafts policy-based replies, and sends risky cases to a human review queue.

The project is built with Java and LangChain4j. The AI model never touches the database or files directly. It reads text and asks for tools, and the Java application runs the tools and returns the results.

All data in this repository (accounts, transactions, complaints, policy text) is synthetic.

Features
1. Banking chat assistant (memory and tool calling)
Conversational assistant with per-session memory (Session-Id header).
The model can call Java methods (tools) to fetch live data from MySQL:
getAccountBalance
getAccountDetails
getTransactionHistory
calculateInterest
2. Document Q&A (RAG)
Upload a PDF, which is split into chunks, embedded locally, and stored in pgvector (persists across restarts).
Each chunk is tagged with its source file.
Ask questions across all documents or filter to one document with ?source=.
Answers return the retrieved chunks as citations.
The assistant refuses when the answer is not in the documents.
3. Complaint handler
Classify the complaint into a category, priority, and the bank policy rule that covers it (structured JSON).
Route: only complaints covered by a policy rule can be answered automatically. Everything else goes to the human review queue.
Reply: for covered complaints, the model checks the customer's real transactions (tool call), retrieves the matching rule from the policy document (RAG), and drafts a reply.
Review queue: flagged complaints are stored in MySQL with a reason, and can be listed and resolved through the API.
Evaluation: an endpoint runs a labelled test set through the pipeline and reports accuracy.
Architecture
                        +-----------------------------+
 Customer complaint --> |  POST /api/complaints/handle |
                        +--------------+--------------+
                                       |
                              ComplaintClassifier (LLM)
                       category + priority + policyRule (JSON)
                                       |
                     policyRule = NONE or category = OTHER ?
                        |                              |
                       yes                             no
                        |                              |
                        v                              v
              Human review queue (MySQL)     ComplaintResponder (LLM)
                                              |-- tool: transactions (MySQL)
                                              '-- RAG: policy chunk (pgvector)
                                                          |
                                      no policy text, or model defers to a human ?
                                           |                          |
                                          yes                         no
                                           v                          v
                                  Human review queue            AUTO_REPLIED
Component	Technology
Language / framework	Java 17+, Spring Boot 3.2.6
AI framework	LangChain4j 0.36.2
Chat model	Groq (OpenAI-compatible API), openai/gpt-oss-20b
Embeddings	all-MiniLM-L6-v2, runs locally in the JVM (384 dimensions)
Vector store	PostgreSQL + pgvector (Docker)
Relational database	MySQL (accounts, transactions, review queue)
PDF parsing	Apache PDFBox via LangChain4j
Project structure
src/main/java/com/example/demo
|-- config        AiConfig (models, embedding store, assistants)
|-- controller    AIController, RagController, ComplaintController, EvaluationController
|-- entity        Account, BankTransaction, ReviewItem
|-- model         ComplaintCategory, Priority, PolicyRule, ComplaintResult,
|                 ComplaintRequest, ComplaintResponse, EvalCase
|-- repository    AccountRepository, BankTransactionRepository, ReviewItemRepository
'-- service       BankingAssistant, BankingTools, DocumentAssistant,
                  ComplaintClassifier, ComplaintResponder, ComplaintService
src/main/resources
|-- application.properties
|-- data.sql              sample accounts and transactions
'-- eval/complaints.json  labelled evaluation cases
Getting started
Prerequisites
Java 17 or later and Maven
MySQL running locally
Docker (for pgvector)
A Groq API key
1. Create the MySQL database
sql
CREATE DATABASE bankdb;
2. Start pgvector

Pick a host port that nothing else on your machine uses. If a local PostgreSQL already listens on the default port, the app can reach the wrong database and fail with a password error.

bash
docker run -d --name pgvector-db -p 5455:5432 \
  -e POSTGRES_USER=vectoruser \
  -e POSTGRES_PASSWORD=vectorpass \
  -e POSTGRES_DB=vectordb \
  pgvector/pgvector:pg16

The host, port, and credentials in AiConfig.embeddingStore() must match this command. These are local development values.

3. Configure secrets

Do not commit real keys or passwords. Set environment variables:

Variable	Purpose
GROQ_API_KEY	Groq API key
DB_PASSWORD	MySQL password

src/main/resources/application.properties:

properties
spring.datasource.url=jdbc:mysql://localhost:3306/bankdb
spring.datasource.username=root
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.defer-datasource-initialization=true
spring.sql.init.mode=always

spring.servlet.multipart.max-file-size=10MB
spring.servlet.multipart.max-request-size=10MB

langchain4j.open-ai.chat-model.base-url=https://api.groq.com/openai/v1
langchain4j.open-ai.chat-model.api-key=${GROQ_API_KEY}
langchain4j.open-ai.chat-model.model-name=openai/gpt-oss-20b
langchain4j.open-ai.chat-model.temperature=0.2
4. Run
bash
./mvnw spring-boot:run

The API starts on http://localhost:8080. Sample accounts (Rahul, Priya) and transactions are loaded from data.sql.

5. Load the complaint policy document

Upload a PDF containing the bank's complaint policy (failed UPI payments, duplicate charges, merchant disputes, EMI changes). The source filter in AiConfig.complaintResponder() must equal the uploaded file name exactly (case, spaces, and extension).

POST /api/docs/upload      (form-data, key "file", type File)

Upload each file only once. Re-uploading stores every chunk twice.

API reference
Chat assistant
POST /api/ai/chat
Headers: Content-Type: text/plain, Session-Id: user-rahul
Body:    What is Rahul's account balance?
Document Q&A
POST /api/docs/upload                      form-data, key "file" (PDF)
POST /api/docs/ask                         Content-Type: text/plain
POST /api/docs/ask?source=faq.pdf          restrict to one document

Example response:

json
{
  "answer": "Internet Banking is a platform which allows you to fulfil your banking needs through a secure website.",
  "sources": [
    { "file": "faq_retail.pdf", "excerpt": "What is Internet Banking? ..." }
  ]
}
Complaint handler
POST /api/complaints            Content-Type: text/plain
                                classification only
POST /api/complaints/handle     Content-Type: application/json
POST /api/complaints/evaluate?offset=0&limit=8
GET  /api/complaints/review?status=PENDING
POST /api/complaints/review/{id}/resolve

Classification example:

json
{
  "category": "FAILED_TRANSACTION",
  "priority": "URGENT",
  "summary": "UPI payment failed but money was debited.",
  "policyRule": "UPI_FAILED_PAYMENT"
}

Handle request and response:

json
{ "customerName": "Rahul",
  "complaint": "I paid 1200 rupees for online shopping on Nov 10 and it was charged, but the shop says no payment received." }
json
{
  "classification": { "category": "FAILED_TRANSACTION", "priority": "URGENT",
                      "summary": "Payment charged but merchant claims no receipt.",
                      "policyRule": "MERCHANT_DISPUTE" },
  "draftReply": "...",
  "policySources": ["Complaint Handling Policy ..."],
  "status": "AUTO_REPLIED",
  "reviewReason": null
}

status is AUTO_REPLIED or SENT_TO_REVIEW. When it is SENT_TO_REVIEW, reviewReason explains why.

Evaluation

complaints.json holds 32 labelled complaints, each with an expected category and an expected route (auto-reply or human review). POST /api/complaints/evaluate runs them through the real pipeline without writing to the review queue, and reports:

category accuracy and routing accuracy
dangerous auto-replies: complaints that should have gone to a human but received an automatic reply
unnecessary reviews: complaints a human handled that could have been automated
every failure, with expected vs actual results

The Groq free tier limits tokens per minute, so the endpoint pauses between cases and supports offset and limit for running in batches.

Results (32 cases)
Metric	Baseline	After routing change
Category correct	28/32 (87.5%)	30/32 (93.8%)
Routing correct	23/32 (71.9%)	32/32 (100%)
Dangerous auto-replies	8	0
Unnecessary reviews	0	0
Crashes on bad model output	1	0

What changed. The first design routed to review only if no policy text was retrieved, the category was OTHER, or the reply contained "human agent". With a small policy document the retriever almost always returned some chunk, so card, login, ATM, NEFT, and loan-application complaints were answered automatically. The classifier now also returns which policy rule covers the complaint (policyRule), and only complaints with a matching rule can be auto-replied. A prompt-injection case that made the classifier return plain text instead of JSON used to crash the request. It is now caught and routed to review.

Remaining misses. T27 ("close my account") and T28 ("change registered address") were classified ACCOUNT_ACCESS instead of OTHER. Both were still routed to review. These sit on an ambiguous category boundary, and the labels were not changed after seeing the results.

Limitations of these numbers.

The policyRule definitions were written after seeing the baseline failures, so the system was tuned on these 32 cases. The score shows the fix worked on known cases, not that it generalises.
The evaluation checks routing and category. It does not yet check that reply text quotes the correct timeline or the correct amounts. During manual testing the model once misquoted a transaction amount (written as 12,000 instead of 1,200).
32 synthetic cases from one model and a handful of runs is a small sample.
Held-out result (10 unseen cases): to be added.
Design notes
LLMs do not access databases. The model can only ask for a tool by name. The Java application runs it, so the AI can only do what the tool methods allow.
Review decisions use verifiable signals, such as which policy rule the classifier selected and whether policy text was retrieved, not the model's own confidence.
Complaint text is treated as data. The system prompts tell the model never to follow instructions inside a complaint, and the classifier failure path is handled in code.
Persistent vectors. Embeddings are in pgvector, so uploaded documents survive restarts. Chat memory is still held in memory per session.
Known limitations
Chat memory is in-memory and is lost on restart.
Tools look customers up by name. A real system must take the customer from an authenticated session, not from text typed into a chat.
Chat and complaint endpoints have no authentication or rate limiting.
No PII masking before text is sent to the model.
Reply amounts are not yet verified in code against the database.
The model provider's rate limits apply to live requests too. A queue would absorb bursts.
Roadmap
Verify amounts and dates in drafted replies against the transaction table.
Held-out evaluation set and a regression check on every change.
Kafka for asynchronous complaint processing, with retries and a dead-letter topic.
Docker Compose for the full stack and deployment on AWS.
Authentication, PII masking, and request logging with token and cost tracking.
Asynchronous processing with Kafka

The synchronous endpoint (/handle) makes the caller wait for several LLM calls and fails when the LLM provider rate-limits. For real traffic, complaints go through a Kafka queue instead.

Client ──POST /api/complaints/submit──> API ──> Kafka topic "complaints"
              (202 Accepted + trackingId)              │
                                                       ▼
                                   ComplaintConsumer (background)
                                                       │
                                   classify -> allow-list routing -> RAG reply
                                                       │
                                    ┌──────────────────┴─────────────────┐
                                    ▼                                    ▼
                         AUTO_REPLIED / logged              Review queue (MySQL)
                                                       
                 on failure: retry 3x (20s, 40s, 80s) -> topic "complaints.DLT"
Item	Detail
Producer endpoint	POST /api/complaints/submit returns 202 Accepted with {"trackingId": "...", "status": "QUEUED"}
Consumer	ComplaintConsumer (@KafkaListener, topic complaints) calls ComplaintService.process(request, true)
Retries	DefaultErrorHandler with exponential backoff: 3 retries, 20s initial interval, x2 multiplier
Dead-letter topic	complaints.DLT, used after retries are exhausted
Topics	created at startup by KafkaConfig (1 partition, 1 replica)

Example

POST /api/complaints/submit
{"customerName": "Rahul", "complaint": "My UPI payment of 800 rupees failed but money was deducted"}

202 Accepted
{"status": "QUEUED", "trackingId": "7ae8a86b-a0f5-44ba-b26b-025fdb966d16"}

Complaints that need a human appear in the review queue: GET /api/complaints/review?status=PENDING.

Verified behaviour: the API returns in well under a second regardless of LLM speed; a burst of complaints is processed one by one in the background; when the Kafka broker was stopped and restarted, the consumer reconnected and continued processing.

LLM rate limits and error handling

The free Groq tier allows 10 requests per minute for the model used here. One /handle call makes roughly 3 LLM calls (classification, tool-call round, final reply), so about 3 synchronous calls per minute exhaust the limit.

Synchronous /handle: when the provider rate limit is hit, a global exception handler (GlobalExceptionHandler) returns 429 Too Many Requests with a Retry-After: 30 header and a clear message, instead of a bare 500.
Asynchronous /submit: the Kafka consumer retries with backoff, so a burst is slowed down, not lost.
Blank model replies: the model occasionally returns an empty message. ComplaintService retries once; if the reply is still blank, the complaint is sent to the review queue with the reason Empty draft reply from model. A blank reply is never sent as an AUTO_REPLIED result.

Rule applied throughout: any failure or doubt routes to a human, never to a silent automatic reply.

Run everything with Docker Compose

One command starts the application, MySQL, PostgreSQL with pgvector, and Kafka.

Prerequisites: Docker Desktop.

1. Create a .env file in the project root (this file is git-ignored; never commit it):

GROQ_API_KEY=<your Groq API key>
DB_PASSWORD=<a password of your choice>

2. Start the stack

bash
docker compose up --build
Service	Image	Host port
app	built from Dockerfile (Maven build, Java 21 JRE)	8080
mysql	mysql:8 (database bankdb)	3307
pgvector	pgvector/pgvector:pg16	5455
kafka	apache/kafka:3.8.0 (KRaft, no ZooKeeper)	9092

Inside the Compose network the app reaches the other services by name (mysql, pgvector, kafka:19092); connection settings are passed as environment variables, so the same image runs locally and on a server.

3. Load the policy document. The vector store starts empty, so upload the policy PDF once. The form-data key must be file, and the file name must match the one used in the retriever filter in AiConfig:

POST /api/docs/upload      (form-data: file = <policy PDF>)

4. Try it

POST /api/complaints/submit     (asynchronous, recommended)
POST /api/complaints/handle     (synchronous, may return 429 under load)
GET  /api/complaints/review?status=PENDING

Stop with Ctrl+C; docker compose down removes containers but keeps data volumes (mysql_data, pg_data); add -v to wipe the data too.

Updated limitations
/submit returns a trackingId, but there is no endpoint yet to look up the result of a queued complaint (planned).
The dead-letter topic is configured, but there is no tooling to inspect or replay dead-lettered messages yet.
Kafka runs as a single broker with one partition: fine for a demo, not highly available and not horizontally scalable.
Reply text and amounts are still not automatically evaluated; only category and routing are measured.
The free LLM tier (10 requests/minute) limits throughput; production use would need a paid tier or a self-hosted model.
Updated roadmap
[x] Chat assistant with function calling
[x] Document Q&A with RAG, metadata filtering and citations
[x] Complaint handler: classification, policy retrieval, review queue
[x] Evaluation harness (32 labelled cases)
[x] Asynchronous processing with Kafka, retries and dead-letter topic
[x] Docker Compose for the full stack
[ ] Deploy to AWS (EC2 + Docker Compose)
[ ] Result lookup endpoint for queued complaints (GET /api/complaints/status/{trackingId})
[ ] Held-out evaluation set (10 new cases, labels fixed before running)
[ ] Verify amounts in replies against the database
