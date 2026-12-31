import { useLayoutEffect } from 'react';
import { useLocation } from 'react-router-dom';

export default function ScrollToTop(){
  const {pathname,hash}=useLocation();

  useLayoutEffect(()=>{
    const previous=window.history.scrollRestoration;
    window.history.scrollRestoration='manual';
    return()=>{window.history.scrollRestoration=previous};
  },[]);

  useLayoutEffect(()=>{
    if(hash){
      let id=hash.slice(1);
      try{id=decodeURIComponent(id)}catch{/* Keep literal IDs when a fragment is not encoded correctly. */}
      const target=document.getElementById(id);
      if(target){target.scrollIntoView({behavior:'instant',block:'start'});return}
    }
    window.scrollTo({top:0,left:0,behavior:'instant'});
  },[pathname,hash]);

  return null;
}
