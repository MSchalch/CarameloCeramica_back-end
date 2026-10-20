package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clientes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Cliente extends EntidadeDominio {

    @Column(name = "codigo_cliente", unique = true, nullable = false)
    private String codigoCliente;

    @Column(nullable = false)
    private String nome;

    @Column(nullable = false)
    private String genero;

    @Column(name = "data_nascimento", nullable = false)
    private LocalDate dataNascimento;

    @Column(unique = true, nullable = false, length = 14)
    private String cpf;

    @Column(nullable = false, length = 20)
    private String telefone;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    private String senha;

    @Column(nullable = false)
    private Integer ranking = 0;

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "preferencias_estilo", columnDefinition = "TEXT")
    private String preferenciasEstilo;

    @OneToMany(mappedBy = "cliente", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Endereco> enderecos = new ArrayList<>();

    @OneToMany(mappedBy = "cliente", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CartaoCredito> cartoes = new ArrayList<>();

    public void setEnderecos(List<Endereco> enderecos) {
        this.enderecos.clear();
        if (enderecos != null) {
            enderecos.forEach(this::addEndereco);
        }
    }

    public void addEndereco(Endereco endereco) {
        this.enderecos.add(endereco);
        endereco.setCliente(this);
    }

    public void setCartoes(List<CartaoCredito> cartoes) {
        this.cartoes.clear();
        if (cartoes != null) {
            cartoes.forEach(this::addCartao);
        }
    }

    public void addCartao(CartaoCredito cartao) {
        this.cartoes.add(cartao);
        cartao.setCliente(this);
    }
}
