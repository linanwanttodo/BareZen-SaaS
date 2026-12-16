# 第 138 步：待验证账号以最后一次注册为准

上线审计 P0-8：攻击者先用受害者邮箱注册并设置自己的密码，账号进入
PENDING；受害者随后注册时只重发验证链接、不覆盖密码，激活后密码仍是
攻击者的。

## 1. 修复

`RegistrationService.register` 对 PENDING 用户的重复注册：

1. 覆盖 `passwordHash` 与 `displayName`（与创建冲突回退路径共用
   `refreshPendingUser`）；
2. 仍作废全部旧令牌并签发新令牌；
3. 已 ACTIVE 用户行为不变（不泄露邮箱是否存在）。

## 2. 验证

新增用例：两次注册不同密码与显示名 → 用第二封邮件令牌验证 →
旧密码 401、新密码 200。identity 全模块测试通过。

## 3. 文件

    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/RegistrationService.java
    backend/services/barezen-identity-service/src/test/java/com/barezen/saas/identity/IdentityApiTest.java

## 4. 对应提交

- fix: 待验证账号重注册覆盖密码与显示名
- docs: 补充预注册劫持修复教程
