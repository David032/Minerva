package com.minerva.advisors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Objects;

public class HmiAdvisor implements BaseAdvisor {

    int order = 0;
    boolean connected =  false;
    private final RestClient hmiClient;
    final Logger logger = LoggerFactory.getLogger(HmiAdvisor.class);


    public HmiAdvisor(){
        this(RestClient.builder().baseUrl(System.getenv("HMI_BASE_URL")).build());
    }

    HmiAdvisor(RestClient hmiClient) {
        this.hmiClient = hmiClient;
        try {
            var response = hmiClient.get().uri("/ping").retrieve().toEntity(String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                connected = true;
            } else {
                logger.warn("HMI is available but could not connect");
            }
        }  catch (ResourceAccessException e) {
            logger.warn("HMI url was defined, but is not available for connecting");
        }
    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        if (connected) {
            var response = hmiClient.post().uri("/LEDS").body("THINKING").retrieve().toEntity(String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                logger.info("LEDS set to thinking");
            } else {
                logger.warn("Failed to set LEDS! Error message: {}", response.getBody());
            }
        }
        return chatClientRequest;
    }


    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        if (connected) {
            String type = Objects.requireNonNull(chatClientRequest.context().get(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY)).toString();
            ResponseEntity<String> response;
            if(type.contains("minerva-heartbeat-")){
                response =  hmiClient.post().uri("/DISPLAY").body("HEARTBEAT").retrieve().toEntity(String.class);
            } else {
                response = hmiClient.post().uri("/DISPLAY").body("THINKING").retrieve().toEntity(String.class);
            }

            if(response.getStatusCode().is2xxSuccessful()){
                logger.info("DISPLAY set");
            } else {
                logger.warn("Failed to set DISPLAY! Error message: {}", response.getBody());
            }
        }

        return callAdvisorChain.nextCall(chatClientRequest);
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        if (connected) {
            var ledResponse = hmiClient.post().uri("/LEDS").body("CLEAR").retrieve().toEntity(String.class);
            if (ledResponse.getStatusCode().is2xxSuccessful()) {
                logger.info("LEDS cleared");
            } else {
                logger.warn("Failed to clear LEDS! Error message: {}", ledResponse.getBody());
            }

            var displayResponse = hmiClient.post().uri("/DISPLAY").body("CLEAR").retrieve().toEntity(String.class);
            if (displayResponse.getStatusCode().is2xxSuccessful()) {
                logger.info("DISPLAY cleared");
            }  else {
                logger.warn("Failed to clear DISPLAY! Error message: {}", displayResponse.getBody());
            }
        }


        return chatClientResponse;
    }

    @Override
    public int getOrder() {
        return this.order;
    }
}
