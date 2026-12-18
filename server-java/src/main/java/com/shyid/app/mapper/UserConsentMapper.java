package com.shyid.app.mapper;

import com.shyid.app.model.MyAppRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.sql.Timestamp;
import java.util.List;

@Mapper
public interface UserConsentMapper {

    @Select("""
            SELECT a.id AS appId, a.name AS name, a.logo_url AS logoUrl,
                   a.homepage_url AS homepageUrl, ac.client_id AS clientId, ac.kind AS kind,
                   REPLACE(REPLACE(c.authorities, 'SCOPE_', ''), ',', ' ') AS scopes,
                   auth.authorizedAt AS authorizedAt,
                   auth.lastUsedAt AS lastUsedAt
              FROM oauth2_authorization_consent c
              JOIN oauth2_registered_client rc ON rc.id = c.registered_client_id
              JOIN app_clients ac ON ac.client_id = rc.client_id
              JOIN apps a ON a.id = ac.app_id
              LEFT JOIN (
                  SELECT registered_client_id, principal_name,
                         MAX(access_token_issued_at) AS authorizedAt,
                         NULLIF(MAX(GREATEST(
                             IFNULL(access_token_issued_at, TIMESTAMP('1970-01-01')),
                             IFNULL(refresh_token_issued_at, TIMESTAMP('1970-01-01'))
                         )), TIMESTAMP('1970-01-01')) AS lastUsedAt
                    FROM oauth2_authorization
                   GROUP BY registered_client_id, principal_name
              ) auth ON auth.registered_client_id = c.registered_client_id
                    AND auth.principal_name = c.principal_name
             WHERE c.principal_name = #{principalName}
             ORDER BY a.name
            """)
    List<MyAppRow> listByPrincipal(@Param("principalName") String principalName);

    @Select("""
            SELECT COUNT(*)
              FROM oauth2_authorization_consent c
              JOIN oauth2_registered_client rc ON rc.id = c.registered_client_id
              JOIN app_clients ac ON ac.client_id = rc.client_id
             WHERE ac.app_id = #{appId}
               AND c.principal_name = #{principalName}
            """)
    long countConsents(@Param("appId") String appId,
                       @Param("principalName") String principalName);

    @Update("""
            UPDATE oauth2_refresh_token_history
               SET status = 'REVOKED', rotated_at = #{now}
             WHERE status = 'ACTIVE'
               AND authorization_id IN (
                   SELECT a.id
                     FROM oauth2_authorization a
                     JOIN oauth2_registered_client rc ON rc.id = a.registered_client_id
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.app_id = #{appId}
                      AND a.principal_name = #{principalName}
               )
            """)
    int revokeRefreshTokensForUserApp(@Param("principalName") String principalName,
                                      @Param("appId") String appId,
                                      @Param("now") Timestamp now);

    @Update("""
            UPDATE oauth2_refresh_token_history
               SET status = 'REVOKED', rotated_at = #{now}
             WHERE status = 'ACTIVE'
               AND authorization_id IN (
                   SELECT a.id
                     FROM oauth2_authorization a
                     JOIN oauth2_registered_client rc ON rc.id = a.registered_client_id
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.client_id = #{clientId}
               )
            """)
    int revokeRefreshTokensByClientId(@Param("clientId") String clientId,
                                      @Param("now") Timestamp now);

    @Delete("""
            DELETE FROM oauth2_authorization
             WHERE principal_name = #{principalName}
               AND registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.app_id = #{appId}
               )
            """)
    int deleteAuthorizations(@Param("principalName") String principalName,
                             @Param("appId") String appId);

    @Delete("""
            DELETE FROM oauth2_authorization_consent
             WHERE principal_name = #{principalName}
               AND registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.app_id = #{appId}
               )
            """)
    int deleteConsents(@Param("principalName") String principalName,
                       @Param("appId") String appId);

    @Delete("""
            DELETE FROM oauth2_authorization
             WHERE registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.client_id = #{clientId}
               )
            """)
    int deleteAuthorizationsByClientId(@Param("clientId") String clientId);

    @Delete("""
            DELETE FROM oauth2_authorization_consent
             WHERE registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.client_id = #{clientId}
               )
            """)
    int deleteConsentsByClientId(@Param("clientId") String clientId);

    @Delete("""
            DELETE FROM oauth2_authorization
             WHERE registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.app_id = #{appId}
               )
            """)
    int deleteAuthorizationsByAppId(@Param("appId") String appId);

    @Delete("""
            DELETE FROM oauth2_authorization_consent
             WHERE registered_client_id IN (
                   SELECT rc.id
                     FROM oauth2_registered_client rc
                     JOIN app_clients ac ON ac.client_id = rc.client_id
                    WHERE ac.app_id = #{appId}
               )
            """)
    int deleteConsentsByAppId(@Param("appId") String appId);
}
