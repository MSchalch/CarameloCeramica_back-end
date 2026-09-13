package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.dto.ChatRequisicaoDTO;
import br.com.ceramicacaramelo.backend.dto.ChatRespostaDTO;
import br.com.ceramicacaramelo.backend.services.ServiceChatIA;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class CtrlChatIA {

    @Autowired
    private ServiceChatIA serviceChatIA;

    @PostMapping("/recomendar")
    public ResponseEntity<ChatRespostaDTO> recomendar(@RequestBody ChatRequisicaoDTO requisicao) {
        ChatRespostaDTO resposta = serviceChatIA.processarMensagem(requisicao);
        return ResponseEntity.ok(resposta);
    }
}
