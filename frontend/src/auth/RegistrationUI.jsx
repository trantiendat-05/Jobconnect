import { useId, useState } from 'react';
import { Link, Navigate } from 'react-router-dom';
import Icon from '../home/Icon';

export function RegistrationGuard({session,children,allowedSignedInRoles=[]}){
  if(session.loading)return <main className="jr-loading" aria-busy="true">Đang tải tài khoản…</main>;
  if(session.user&&!allowedSignedInRoles.includes(session.user.role))return <Navigate to={{CANDIDATE:'/candidate',EMPLOYER:'/employer',ADMIN:'/admin'}[session.user.role]||'/'} replace/>;
  return children;
}

export function RegistrationField({label,hint,type='text',...props}){
  const id=useId();
  const [visible,setVisible]=useState(false);
  const password=type==='password';
  return <div className="jr-field"><label htmlFor={id}>{label}{props.required&&<span aria-hidden="true"> *</span>}</label><div className={password?'jr-password-input':''}><input {...props} id={id} aria-label={label} aria-describedby={hint?id+'-hint':undefined} type={password&&visible?'text':type}/>{password&&<button type="button" onClick={()=>setVisible(value=>!value)} aria-label={(visible?'Ẩn ':'Hiện ')+label.toLowerCase()} aria-pressed={visible}>{visible?'Ẩn':'Hiện'}</button>}</div>{hint&&<small id={id+'-hint'}>{hint}</small>}</div>;
}

export function RegistrationFeedback({registration}){
  return <>{registration.stage!=='new'&&<div className="jr-created" role="status"><Icon name="check" size={18}/><p>Tài khoản đã được tạo. {registration.stage==='created'?'Nếu đăng nhập tự động chưa thành công, bạn có thể thử lại hoặc đăng nhập bên dưới.':'Bạn có thể thử lưu lại thông tin hoặc bổ sung sau trong hồ sơ cá nhân.'}</p></div>}{registration.error&&<div className="jr-error" role="alert">{registration.error}</div>}</>;
}

export function RegistrationSubmit({registration,children}){
  return <><button type="submit" className="jc-button jc-button-primary jr-submit" disabled={registration.busy}>{registration.busy?'Đang xử lý…':registration.stage!=='new'?'Thử lại':children}<Icon name="arrow" size={18}/></button>{registration.error&&registration.stage==='authenticated'&&<button type="button" className="jr-continue" disabled={registration.busy} onClick={registration.continueLater}>Tiếp tục, bổ sung thông tin sau</button>}<p className="jr-signin">Đã có tài khoản? <Link to="/login">Đăng nhập</Link></p></>;
}
