package com.example.spring_ai_faq.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
public class FaqController {
    private final ChatClient chatClient;

    private final VectorStore vectorStore;

    @Value("classpath:/prompts/rag-prompt-template.st")
    private Resource ragPromptTemplate;


    public FaqController(ChatClient.Builder chatClientBuilder, VectorStore vectorStore) {
        this.chatClient = chatClientBuilder.build();
        this.vectorStore = vectorStore;
    }

    @GetMapping("/faq")
    public Flux<String> faq(@RequestParam(value = "message",defaultValue = /*"How can i buy tickets for the Olympic Games Paris 2024"*/ "summarize about Nitin") String message){
        List<Document> simmilarDocument = vectorStore.similaritySearch(SearchRequest.query(message).withTopK(2));
        List<String> contentList = simmilarDocument.stream().map(Document::getContent).toList();
        PromptTemplate promptTemplate = new PromptTemplate(ragPromptTemplate);
        Map<String, Object> promptParameters = new HashMap<>();
        promptParameters.put("input",message);
        promptParameters.put("documents", String.join("\n",contentList));
        Prompt prompt = promptTemplate.create(promptParameters);

        return chatClient.prompt(prompt).stream().content();
    }
}
