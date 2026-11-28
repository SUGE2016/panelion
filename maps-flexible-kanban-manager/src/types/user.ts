import type { Authorities } from './router'

export interface Principal {
  realName?: string;
  roles?: string;
  userType?: string,
  office?: string,
  email?: string,
  username: string,
  eMail?: string,
  user_id?: string;
  department?: string;
  authorities?: Authorities;
}

export interface Token {
  access_token: string;
  refresh_token: string;
  expires_at: string;
  token_type: string;
}

export interface ResponsePrincipal extends Principal {
  authorities: Authorities,
  details: Principal
}