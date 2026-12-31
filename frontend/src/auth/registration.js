import { useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, saveTokens } from '../api';

const homes={CANDIDATE:'/candidate',EMPLOYER:'/employer',ADMIN:'/admin'};

export function useRegistration(session,role){
  const navigate=useNavigate();
  const [busy,setBusy]=useState(false),[error,setError]=useState(''),[stage,setStage]=useState('new');
  const account=useRef(null),authenticated=useRef(false),submitting=useRef(false);
  const finish=async()=>{
    const me=await api.get('/users/me');
    await session.reload();
    navigate(homes[me.role]||'/',{replace:true});
  };
  const submit=async(form)=>{
    if(submitting.current)return;
    setError('');
    if(!form.fullName.trim()){setError('Vui lòng nhập họ và tên.');return}
    if(!form.password.trim()){setError('Vui lòng nhập mật khẩu.');return}
    if(new TextEncoder().encode(form.password).length>72){setError('Mật khẩu quá dài. Vui lòng sử dụng mật khẩu ngắn hơn.');return}
    if(form.password!==form.confirmPassword){setError('Mật khẩu xác nhận chưa trùng khớp.');return}
    submitting.current=true;setBusy(true);
    try{
      if(!account.current){
        const payload={fullName:form.fullName.trim(),email:form.email.trim(),password:form.password};
        await api.post(`/auth/register/${role}`,payload);
        account.current=payload;setStage('created');
      }
      if(!authenticated.current){
        const {email,password}=account.current;
        saveTokens(await api.post('/auth/login',{email,password}));
        authenticated.current=true;setStage('authenticated');
      }
      if(role==='employer'&&(form.phone.trim()||form.jobTitle.trim())){
        await api.patch('/employers/me/profile',{fullName:account.current.fullName,phone:form.phone.trim(),jobTitle:form.jobTitle.trim()});
      }
      await finish();
    }catch(e){
      const detail=e.status===409?'Email này đã được sử dụng. Bạn có thể đăng nhập hoặc dùng email khác.':e.status===401?'Chưa thể đăng nhập tự động. Vui lòng thử lại hoặc đăng nhập bằng tài khoản vừa tạo.':e.status>=500?'Máy chủ chưa sẵn sàng. Vui lòng thử lại sau.':e.status?e.message:'Không thể kết nối máy chủ. Vui lòng kiểm tra kết nối và thử lại.';
      setError(detail);
    }finally{submitting.current=false;setBusy(false)}
  };
  const continueLater=async()=>{
    if(submitting.current)return;
    submitting.current=true;setBusy(true);setError('');
    try{await finish()}catch{setError('Chưa tải được tài khoản. Vui lòng thử lại hoặc đăng nhập lại.')}finally{submitting.current=false;setBusy(false)}
  };
  return {busy,error,stage,submit,continueLater};
}
