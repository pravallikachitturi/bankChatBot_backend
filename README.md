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
