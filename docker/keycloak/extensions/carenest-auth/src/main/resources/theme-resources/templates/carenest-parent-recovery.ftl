<#import "template.ftl" as layout>
<@layout.registrationLayout displayInfo=false; section>
  <#if section == "header">
    Quên mật khẩu
  <#elseif section == "form">
    <p>Nhập số điện thoại đã đăng ký với nhà trường để nhận mật khẩu tạm qua SMS.</p>
    <form action="${url.loginAction}" method="post">
      <input type="hidden" name="recoveryChannel" value="sms">
      <div class="${properties.kcFormGroupClass!}">
        <label for="phone" class="${properties.kcLabelClass!}">Số điện thoại đã đăng ký</label>
        <input class="${properties.kcInputClass!}" id="phone" name="phone" type="tel" autocomplete="tel"
               maxlength="40" required autofocus>
      </div>
      <button class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!}"
              type="submit">Gửi mật khẩu tạm</button>
    </form>
    <form action="${url.loginAction}" method="post" class="${properties.kcFormGroupClass!}">
      <input type="hidden" name="recoveryChannel" value="email">
      <button class="${properties.kcButtonClass!}" type="submit">Nhân viên · Khôi phục qua email</button>
    </form>
    <a href="${url.loginRestartFlowUrl}">Quay lại đăng nhập</a>
  </#if>
</@layout.registrationLayout>
