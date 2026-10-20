package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "pecas")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Peca extends EntidadeDominio {

    @Column(unique = true, nullable = false, length = 100)
    private String sku;

    @Column(nullable = false)
    private String nome;

    @Column(name = "artesao_marca", nullable = false)
    private String artesaoMarca;

    @Column(nullable = false, length = 100)
    private String categoria;

    @Column(name = "tipo_argila", nullable = false, length = 100)
    private String tipoArgila;

    @Column(name = "tipo_esmalte", nullable = false, length = 100)
    private String tipoEsmalte;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal altura;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal diametro;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal peso;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal volume;

    @Column(name = "vai_ao_forno", nullable = false)
    private Boolean vaiAoForno = true;

    @Column(name = "vai_ao_microondas", nullable = false)
    private Boolean vaiAoMicroondas = true;

    @Column(name = "grupo_precificacao", nullable = false, length = 100)
    private String grupoPrecificacao;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal custo = BigDecimal.ZERO;

    @Column(name = "margem_lucro", nullable = false, precision = 5, scale = 2)
    private BigDecimal margemLucro = new BigDecimal("30.00");

    @Column(name = "valor_venda", nullable = false, precision = 10, scale = 2)
    private BigDecimal valorVenda = BigDecimal.ZERO;

    @Column(nullable = false)
    private Integer estoque = 0;

    @Column(name = "imagem_url", columnDefinition = "TEXT")
    private String imagemUrl;

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "motivo_inativacao")
    private String motivoInativacao;

    @Column(name = "categoria_inativacao", length = 100)
    private String categoriaInativacao;

    @Column(name = "motivo_ativacao")
    private String motivoAtivacao;

    @Column(name = "categoria_ativacao", length = 100)
    private String categoriaAtivacao;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "peca_categorias", joinColumns = @JoinColumn(name = "peca_id"))
    @Column(name = "categoria")
    private List<String> categoriasAdicionais = new ArrayList<>();

    // Campos transientes para regras de negócio de Entrada de Estoque (RF0051, RN0050, RN0061, RN0064) e Margem (RN0014)
    @Transient
    private Boolean autorizacaoGerente = false;

    @Transient
    private Integer quantidadeEntrada;

    @Transient
    private String fornecedorEntrada;

    @Transient
    private java.time.LocalDate dataEntrada;
}
