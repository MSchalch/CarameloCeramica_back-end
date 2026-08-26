CREATE TABLE clientes (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    codigo_cliente VARCHAR(255) NOT NULL UNIQUE,
    nome VARCHAR(255) NOT NULL,
    genero VARCHAR(255) NOT NULL,
    data_nascimento DATE NOT NULL,
    cpf VARCHAR(14) NOT NULL UNIQUE,
    telefone VARCHAR(20) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    senha VARCHAR(255) NOT NULL,
    ranking INTEGER NOT NULL DEFAULT 0,
    ativo BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE enderecos (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    identificacao VARCHAR(255) NOT NULL,
    tipo_residencia VARCHAR(255) NOT NULL,
    logradouro VARCHAR(255) NOT NULL,
    numero VARCHAR(255) NOT NULL,
    bairro VARCHAR(255) NOT NULL,
    cep VARCHAR(10) NOT NULL,
    cidade VARCHAR(255) NOT NULL,
    estado VARCHAR(2) NOT NULL,
    pais VARCHAR(255) NOT NULL,
    observacoes VARCHAR(255),
    tipo_endereco VARCHAR(50) NOT NULL,
    cliente_id BIGINT NOT NULL,
    CONSTRAINT fk_enderecos_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id) ON DELETE CASCADE
);

CREATE TABLE cartoes_credito (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    numero VARCHAR(19) NOT NULL,
    nome_impresso VARCHAR(255) NOT NULL,
    bandeira VARCHAR(255) NOT NULL,
    codigo_seguranca VARCHAR(4) NOT NULL,
    preferencial BOOLEAN NOT NULL DEFAULT FALSE,
    cliente_id BIGINT NOT NULL,
    CONSTRAINT fk_cartoes_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id) ON DELETE CASCADE
);
