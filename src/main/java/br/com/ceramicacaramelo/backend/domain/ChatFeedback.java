package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "chat_feedbacks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatFeedback extends EntidadeDominio {

    @Column(name = "cliente_id")
    private Long clienteId;

    @Column(name = "pergunta_usuario", nullable = false, columnDefinition = "TEXT")
    private String perguntaUsuario;

    @Column(name = "resposta_bot", nullable = false, columnDefinition = "TEXT")
    private String respostaBot;

    @Column(name = "pecas_recomendadas", columnDefinition = "TEXT")
    private String pecasRecomendadas;

    @Column(name = "categoria_foco", length = 150)
    private String categoriaFoco;

    @Column(name = "avaliacao", nullable = false, length = 20)
    private String avaliacao; // "UTIL" ou "NAO_UTIL"

    @Column(name = "comentario", columnDefinition = "TEXT")
    private String comentario;

    @Column(name = "incorporado_treinamento", nullable = false)
    private Boolean incorporadoTreinamento = false;
}
